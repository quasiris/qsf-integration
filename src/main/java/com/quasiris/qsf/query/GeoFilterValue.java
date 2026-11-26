package com.quasiris.qsf.query;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Value of a geo filter: a reference point (WGS84) and an optional radius in meters.
 * Without a radius the geo filter does not restrict the result; it only provides the reference point
 * for distance fields, distance sorting and the distance facet.
 */
public class GeoFilterValue implements Serializable {

    private double lat;
    private double lon;
    private Integer radius;

    public GeoFilterValue() {
    }

    public GeoFilterValue(double lat, double lon, Integer radius) {
        this.lat = lat;
        this.lon = lon;
        this.radius = radius;
    }

    public double getLat() {
        return lat;
    }

    public void setLat(double lat) {
        this.lat = lat;
    }

    public double getLon() {
        return lon;
    }

    public void setLon(double lon) {
        this.lon = lon;
    }

    public Integer getRadius() {
        return radius;
    }

    public void setRadius(Integer radius) {
        this.radius = radius;
    }

    public boolean hasRadius() {
        return radius != null;
    }

    /**
     * @return the point as {"lat": …, "lon": …}, the format Elasticsearch/OpenSearch accept for geo_point
     */
    public Map<String, Object> toPoint() {
        Map<String, Object> point = new LinkedHashMap<>();
        point.put("lat", lat);
        point.put("lon", lon);
        return point;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        GeoFilterValue that = (GeoFilterValue) o;
        return Double.compare(lat, that.lat) == 0 && Double.compare(lon, that.lon) == 0 && Objects.equals(radius, that.radius);
    }

    @Override
    public int hashCode() {
        return Objects.hash(lat, lon, radius);
    }

    @Override
    public String toString() {
        return lat + "," + lon + (radius == null ? "" : ":" + radius);
    }
}
