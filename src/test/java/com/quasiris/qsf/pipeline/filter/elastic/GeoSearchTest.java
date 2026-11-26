package com.quasiris.qsf.pipeline.filter.elastic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.quasiris.qsf.config.DistanceFieldDTO;
import com.quasiris.qsf.config.QsfSearchConfigDTO;
import com.quasiris.qsf.config.QsfSearchConfigUtil;
import com.quasiris.qsf.dto.error.GeoSearchException;
import com.quasiris.qsf.dto.query.SearchFilterDTO;
import com.quasiris.qsf.dto.query.SearchQueryDTO;
import com.quasiris.qsf.dto.response.Document;
import com.quasiris.qsf.dto.response.FacetValue;
import com.quasiris.qsf.dto.response.SearchResult;
import com.quasiris.qsf.pipeline.PipelineContainer;
import com.quasiris.qsf.pipeline.PipelineContainerException;
import com.quasiris.qsf.pipeline.filter.elastic.bean.ElasticResult;
import com.quasiris.qsf.pipeline.filter.qsql.parser.QsfqlParserTestUtil;
import com.quasiris.qsf.query.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Geo search: geo filter (GET/POST), distance sort via sort mapping, distance fields and the distance facet.
 */
class GeoSearchTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DISTANCE_SORT =
            "[{\"_geo_distance\": {\"standort\": \"$geo.standort\", \"order\": \"asc\", \"unit\": \"m\"}}]";

    // ---------------------------------------------------------------- filter

    @Test
    void getGeoFilterWithRadiusBecomesGeoDistanceFilter() throws Exception {
        SearchQuery query = QsfqlParserTestUtil.createQuery("q=*", "f.standort.geo=50.972,11.0117:500");
        SearchFilter filter = query.getSearchFilterById("standort");
        assertEquals(FilterType.GEO, filter.getFilterType());
        assertEquals(new GeoFilterValue(50.972, 11.0117, 500), filter.getGeoValue());

        QsfqlFilterMapper mapper = new QsfqlFilterMapper(QsfSearchConfigUtil.initSearchConfig());
        JsonNode json = mapper.computeFilter(filter, "standort");
        assertEquals(MAPPER.readTree("[{\"geo_distance\":{\"distance\":\"500m\",\"standort\":{\"lat\":50.972,\"lon\":11.0117}}}]"), json);
    }

    @Test
    void getGeoFilterWithoutRadiusDoesNotFilter() throws Exception {
        ObjectNode elasticQuery = transform(createTransformer(false), "q=*", "f.standort.geo=50.972,11.0117");
        assertFalse(elasticQuery.toString().contains("geo_distance\":{\"distance"), elasticQuery.toString());
    }

    @Test
    void geoFilterNotIsMustNot() throws Exception {
        SearchFilter filter = new SearchFilter();
        filter.setId("standort");
        filter.setFilterType(FilterType.GEO);
        filter.setFilterOperator(FilterOperator.NOT);
        filter.setGeoValue(new GeoFilterValue(50.972, 11.0117, 500));
        QsfqlFilterMapper mapper = new QsfqlFilterMapper(QsfSearchConfigUtil.initSearchConfig());
        JsonNode json = mapper.getFilterAsJson(Collections.singletonList(filter));
        assertTrue(json.get(0).get("bool").has("must_not"), json.toString());
        assertTrue(json.get(0).get("bool").get("must_not").get(0).has("geo_distance"), json.toString());
    }

    @Test
    void invalidGetGeoFilterThrowsGeoSearchException() {
        GeoSearchException e = assertThrows(GeoSearchException.class,
                () -> QsfqlParserTestUtil.createQuery("q=*", "f.standort.geo=50.972,11.0117:2km"));
        assertEquals(GeoSearchException.RADIUS_INVALID, e.getErrorCode());
    }

    @Test
    void postGeoFilterIsMappedLikeGet() {
        SearchFilterDTO dto = new SearchFilterDTO();
        dto.setId("standort");
        dto.setName("standort");
        dto.setFilterType(com.quasiris.qsf.dto.query.FilterType.GEO);
        Map<String, Object> point = new LinkedHashMap<>();
        point.put("lat", 50.972);
        point.put("lon", 11.0117);
        dto.setPoint(point);
        dto.setRadius(500);
        SearchQueryDTO queryDTO = new SearchQueryDTO();
        queryDTO.setQ("*");
        queryDTO.setSearchFilters(new ArrayList<>(Collections.singletonList(dto)));

        SearchQuery query = SearchQueryMapper.map(queryDTO);
        SearchFilter filter = query.getSearchFilterById("standort");
        assertEquals(FilterType.GEO, filter.getFilterType());
        assertEquals(new GeoFilterValue(50.972, 11.0117, 500), filter.getGeoValue());

        // and back
        SearchQueryDTO mappedBack = SearchQueryDTOMapper.map(query);
        SearchFilterDTO back = (SearchFilterDTO) mappedBack.getSearchFilters().get(0);
        assertEquals(com.quasiris.qsf.dto.query.FilterType.GEO, back.getFilterType());
        assertEquals(point, back.getPoint());
        assertEquals(500, back.getRadius());
    }

    @Test
    void postGeoFilterWithArrayPointIsRejected() {
        SearchFilterDTO dto = new SearchFilterDTO();
        dto.setId("standort");
        dto.setFilterType(com.quasiris.qsf.dto.query.FilterType.GEO);
        dto.setPoint(Arrays.asList(50.97, 11.01));
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> SearchQueryMapper.map(dto));
        assertEquals(GeoSearchException.POINT_INVALID, e.getErrorCode());
    }

    // ---------------------------------------------------------------- sort

    @Test
    void distanceSortGetsReferencePointFromGeoFilter() throws Exception {
        ElasticQsfqlQueryTransformer transformer = createTransformer(true);
        ObjectNode elasticQuery = transform(transformer, "q=*", "f.standort.geo=50.972,11.0117:1000", "sort=entfernung");
        assertEquals(MAPPER.readTree("[{\"_geo_distance\":{\"standort\":{\"lat\":50.972,\"lon\":11.0117},\"order\":\"asc\",\"unit\":\"m\"}}]"),
                elasticQuery.get("sort"));
    }

    @Test
    void distanceSortWithReferencePointOnly() throws Exception {
        ObjectNode elasticQuery = transform(createTransformer(true), "q=*", "f.standort.geo=50.972,11.0117", "sort=entfernung");
        assertEquals(50.972, elasticQuery.get("sort").get(0).get("_geo_distance").get("standort").get("lat").asDouble(), 1e-9);
    }

    @Test
    void distanceSortWithoutReferencePointIsPointMissing() {
        GeoSearchException e = assertThrows(GeoSearchException.class,
                () -> transform(createTransformer(true), "q=*", "sort=entfernung"));
        assertEquals(GeoSearchException.POINT_MISSING, e.getErrorCode());
        assertTrue(e.getMessage().contains("f.standort.geo"), e.getMessage());
    }

    // ---------------------------------------------------------------- distance field

    @Test
    void distanceFieldBecomesScriptFieldWithItsName() throws Exception {
        ObjectNode elasticQuery = transform(createTransformer(true), "q=*", "f.standort.geo=50.972,11.0117:1000");
        JsonNode script = elasticQuery.get("script_fields").get("entfernung").get("script");
        assertEquals(GeoQueryHelper.DISTANCE_SCRIPT, script.get("source").asText());
        assertEquals("standort", script.get("params").get("field").asText());
        assertEquals(50.972, script.get("params").get("lat").asDouble(), 1e-9);
        assertEquals(11.0117, script.get("params").get("lon").asDouble(), 1e-9);
        assertTrue(elasticQuery.has("_source"));
    }

    @Test
    void distanceFieldWithoutReferencePointIsNotComputed() throws Exception {
        ObjectNode elasticQuery = transform(createTransformer(true), "q=*");
        assertFalse(elasticQuery.has("script_fields"), elasticQuery.toString());
    }

    @Test
    void distanceFieldIsSingleValueInDocument() throws Exception {
        Elastic2SearchResultMappingTransformer transformer = createResultTransformer("q=*", "f.standort.geo=50.972,11.0117");
        ElasticResult elasticResult = MAPPER.readValue("{\"took\":1,\"hits\":{\"total\":1,\"hits\":[" +
                "{\"_id\":\"1\",\"_source\":{\"kantine\":\"TKS\"},\"fields\":{\"entfernung\":[449],\"other\":[1,2]}}]}}", ElasticResult.class);
        SearchResult result = transformer.transform(elasticResult);
        Document document = result.getDocuments().get(0);
        assertEquals(449, document.getDocument().get("entfernung"));
        assertEquals(Arrays.asList(1, 2), document.getDocument().get("other"));
    }

    // ---------------------------------------------------------------- facet

    @Test
    void distanceFacetIgnoresItsOwnRadius() throws Exception {
        ObjectNode elasticQuery = transform(createTransformer(true), "q=*", "f.standort.geo=50.972,11.0117:1000", "f.tag=2026-11-24");
        JsonNode aggs = elasticQuery.get("aggs").get("qsc_filtered").get("aggs");
        JsonNode wrapper = aggs.get("entfernung_filter_wrapper");
        assertNotNull(wrapper, aggs.toString());
        String wrapperFilter = wrapper.get("filter").toString();
        assertFalse(wrapperFilter.contains("geo_distance"), wrapperFilter);
        assertTrue(wrapperFilter.contains("2026-11-24"), wrapperFilter);

        JsonNode geoDistance = wrapper.get("aggs").get("entfernung").get("geo_distance");
        assertEquals("standort", geoDistance.get("field").asText());
        assertEquals(50.972, geoDistance.get("origin").get("lat").asDouble(), 1e-9);
        assertEquals(4, geoDistance.get("ranges").size());
        assertEquals(0, geoDistance.get("ranges").get(1).get("from").asInt());
        assertEquals(1000, geoDistance.get("ranges").get(1).get("to").asInt());

        // the geo filter itself is in the post filter
        assertTrue(elasticQuery.get("post_filter").toString().contains("geo_distance"), elasticQuery.toString());
    }

    @Test
    void distanceFacetWithoutReferencePointIsNotComputed() throws Exception {
        ObjectNode elasticQuery = transform(createTransformer(true), "q=*");
        assertFalse(elasticQuery.toString().contains("entfernung_filter_wrapper"), elasticQuery.toString());
    }

    @Test
    void distanceFacetResultHasFilterAndSelectedRing() throws Exception {
        Elastic2SearchResultMappingTransformer transformer = createResultTransformer("q=*", "f.standort.geo=50.972,11.0117:1000");
        ElasticResult elasticResult = MAPPER.readValue("{\"took\":1,\"hits\":{\"total\":0,\"hits\":[]}," +
                "\"aggregations\":{\"entfernung\":{\"buckets\":[" +
                "{\"key\":\"500\",\"from\":0.0,\"to\":500.0,\"doc_count\":7}," +
                "{\"key\":\"1000\",\"from\":0.0,\"to\":1000.0,\"doc_count\":11}]}}}", ElasticResult.class);
        SearchResult result = transformer.transform(elasticResult);
        com.quasiris.qsf.dto.response.Facet facet = result.getFacetById("entfernung");
        assertEquals("distance", facet.getType());
        FacetValue ring500 = facet.getValues().get(0);
        FacetValue ring1000 = facet.getValues().get(1);
        assertEquals(500, ring500.getValue());
        assertEquals(7L, ring500.getCount());
        assertEquals("f.standort.geo=50.972,11.0117:500", ring500.getFilter());
        assertFalse(ring500.getSelected());
        assertEquals(11L, ring1000.getCount());
        assertTrue(ring1000.getSelected());
    }

    // ---------------------------------------------------------------- helpers

    private ElasticQsfqlQueryTransformer createTransformer(boolean multiSelect) {
        ElasticQsfqlQueryTransformer transformer = new ElasticQsfqlQueryTransformer();
        QsfSearchConfigDTO config = QsfSearchConfigUtil.initSearchConfig();
        config.getFilter().setMultiSelectFilter(multiSelect);
        config.getDisplay().getDistanceFields().add(new DistanceFieldDTO("entfernung", "standort", "standort"));
        transformer.setSearchConfig(config);
        transformer.setProfile(Profiles.matchAll());
        transformer.addSortMapping("entfernung", DISTANCE_SORT);

        DistanceFacet facet = new DistanceFacet();
        facet.setId("entfernung");
        facet.setName("entfernung");
        facet.setFieldName("standort");
        facet.setGeoField("standort");
        facet.setOperator(FilterOperator.OR);
        facet.setRings(Arrays.asList(500, 1000, 2000, 5000));
        transformer.addAggregation(facet);
        return transformer;
    }

    private ObjectNode transform(ElasticQsfqlQueryTransformer transformer, String... parameters) throws Exception {
        SearchQuery searchQuery = QsfqlParserTestUtil.createQuery(parameters);
        PipelineContainer pipelineContainer = new PipelineContainer(null, null);
        pipelineContainer.setSearchQuery(searchQuery);
        try {
            transformer.transform(pipelineContainer);
        } catch (PipelineContainerException e) {
            throw e;
        }
        return transformer.getElasticQuery();
    }

    private Elastic2SearchResultMappingTransformer createResultTransformer(String... parameters) throws Exception {
        Elastic2SearchResultMappingTransformer transformer = new Elastic2SearchResultMappingTransformer();
        QsfSearchConfigDTO config = QsfSearchConfigUtil.initSearchConfig();
        config.getFilter().setFilterPrefix("f.");
        config.getDisplay().getDistanceFields().add(new DistanceFieldDTO("entfernung", "standort", "standort"));
        transformer.setSearchConfig(config);
        transformer.addFacetTypeMapping("entfernung", "distance");
        transformer.getFacetMapping().get("entfernung").setGeoField("standort");
        PipelineContainer pipelineContainer = new PipelineContainer(null, null);
        pipelineContainer.setSearchQuery(QsfqlParserTestUtil.createQuery(parameters));
        transformer.init(pipelineContainer);
        return transformer;
    }
}
