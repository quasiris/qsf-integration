package com.quasiris.qsf.pipeline.filter.elastic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.quasiris.qsf.config.DistanceFieldDTO;
import com.quasiris.qsf.dto.error.GeoSearchException;
import com.quasiris.qsf.query.BaseSearchFilter;
import com.quasiris.qsf.query.BoolSearchFilter;
import com.quasiris.qsf.query.FilterType;
import com.quasiris.qsf.query.GeoFilterValue;
import com.quasiris.qsf.query.SearchFilter;
import com.quasiris.qsf.query.SearchQuery;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Geo search support for the Elasticsearch query: reference points as parameters, distance script fields
 * and the check for distance sorts without a reference point.
 */
public final class GeoQueryHelper {

    /**
     * Prefix of the parameters that hold the reference point of a geo filter, e.g. {@code $geo.standort}.
     */
    public static final String GEO_PARAMETER_PREFIX = "geo.";

    /**
     * Distance in whole meters, null for documents without a location.
     * Painless does not allow null and a primitive long in one ternary expression, so it is an if/return.
     */
    static final String DISTANCE_SCRIPT =
            "if (doc[params.field].size() == 0) { return null; } " +
            "return Math.round(doc[params.field].arcDistance(params.lat, params.lon));";

    private GeoQueryHelper() {
    }

    /**
     * @return the reference point of every geo filter as parameter {@code geo.<filterId>} = {"lat": …, "lon": …}
     */
    public static Map<String, Object> geoParameters(SearchQuery searchQuery) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (searchQuery != null) {
            collectGeoParameters(searchQuery.getSearchFilterList(), parameters);
        }
        return parameters;
    }

    /**
     * @return the reference point of the geo filter with the given id, or null
     */
    public static GeoFilterValue findGeoValue(SearchQuery searchQuery, String filterId) {
        if (searchQuery == null || filterId == null) {
            return null;
        }
        return findGeoValue(searchQuery.getSearchFilterList(), filterId);
    }

    private static GeoFilterValue findGeoValue(List<BaseSearchFilter> filters, String filterId) {
        if (filters == null) {
            return null;
        }
        for (BaseSearchFilter filter : filters) {
            if (filter instanceof SearchFilter) {
                SearchFilter searchFilter = (SearchFilter) filter;
                if (searchFilter.getFilterType() == FilterType.GEO
                        && searchFilter.getGeoValue() != null
                        && filterId.equals(searchFilter.getId())) {
                    return searchFilter.getGeoValue();
                }
            } else if (filter instanceof BoolSearchFilter) {
                BoolSearchFilter boolSearchFilter = (BoolSearchFilter) filter;
                GeoFilterValue value = findGeoValue(boolSearchFilter.getFilters(), filterId);
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    private static void collectGeoParameters(List<BaseSearchFilter> filters, Map<String, Object> parameters) {
        if (filters == null) {
            return;
        }
        for (BaseSearchFilter filter : filters) {
            if (filter instanceof SearchFilter) {
                SearchFilter searchFilter = (SearchFilter) filter;
                if (searchFilter.getFilterType() == FilterType.GEO && searchFilter.getGeoValue() != null) {
                    parameters.putIfAbsent(GEO_PARAMETER_PREFIX + searchFilter.getId(), searchFilter.getGeoValue().toPoint());
                }
            } else if (filter instanceof BoolSearchFilter) {
                BoolSearchFilter boolSearchFilter = (BoolSearchFilter) filter;
                collectGeoParameters(boolSearchFilter.getFilters(), parameters);
            }
        }
    }

    /**
     * A sort that references {@code $geo.<field>} needs a reference point. If the placeholder is still
     * in the query after the parameter replacement, the request has no geo filter for that field.
     *
     * @throws GeoSearchException with {@link GeoSearchException#POINT_MISSING}
     */
    public static void assertReferencePoints(JsonNode sort) {
        String placeholder = findGeoPlaceholder(sort);
        if (placeholder != null) {
            String field = placeholder.substring(1 + GEO_PARAMETER_PREFIX.length());
            throw new GeoSearchException(GeoSearchException.POINT_MISSING,
                    "The sort needs a reference point for the field " + field + ". Add the geo filter f."
                            + field + ".geo=lat,lon or f." + field + ".geo=lat,lon:radius.");
        }
    }

    static String findGeoPlaceholder(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.isTextual() && node.textValue().startsWith("$" + GEO_PARAMETER_PREFIX)) {
            return node.textValue();
        }
        if (node.isContainerNode()) {
            Iterator<JsonNode> it = node.elements();
            while (it.hasNext()) {
                String found = findGeoPlaceholder(it.next());
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /**
     * Adds an Elasticsearch script field for every distance field whose geo filter has a reference point.
     * Distance fields without a reference point are skipped.
     */
    public static void addDistanceScriptFields(ObjectNode elasticQuery, SearchQuery searchQuery, List<DistanceFieldDTO> distanceFields) {
        if (distanceFields == null || distanceFields.isEmpty()) {
            return;
        }
        boolean added = false;
        for (DistanceFieldDTO distanceField : distanceFields) {
            GeoFilterValue geoValue = findGeoValue(searchQuery, distanceField.getGeoField());
            if (geoValue == null || distanceField.getName() == null) {
                continue;
            }
            ObjectNode scriptFields = elasticQuery.has("script_fields") && elasticQuery.get("script_fields").isObject()
                    ? (ObjectNode) elasticQuery.get("script_fields")
                    : elasticQuery.putObject("script_fields");
            ObjectNode script = scriptFields.putObject(distanceField.getName()).putObject("script");
            script.put("lang", "painless");
            script.put("source", DISTANCE_SCRIPT);
            ObjectNode params = script.putObject("params");
            params.put("field", distanceField.getFieldName());
            params.put("lat", geoValue.getLat());
            params.put("lon", geoValue.getLon());
            added = true;
        }
        if (added && !elasticQuery.has("_source")) {
            // with script_fields Elasticsearch only returns the _source when it is requested
            elasticQuery.put("_source", true);
        }
    }
}
