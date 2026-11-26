package com.quasiris.qsf.query;

import com.quasiris.qsf.dto.error.GeoSearchException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GeoFilterParserTest {

    @Test
    void parsePointWithRadius() {
        GeoFilterValue value = GeoFilterParser.parse("50.97200,11.01171:500");
        assertEquals(50.972, value.getLat(), 1e-9);
        assertEquals(11.01171, value.getLon(), 1e-9);
        assertEquals(500, value.getRadius());
        assertTrue(value.hasRadius());
    }

    @Test
    void parsePointWithoutRadiusIsReferencePointOnly() {
        GeoFilterValue value = GeoFilterParser.parse("50.972,11.0117");
        assertNull(value.getRadius());
        assertFalse(value.hasRadius());
    }

    @Test
    void parseNegativeCoordinatesAndSpaces() {
        GeoFilterValue value = GeoFilterParser.parse(" -33.8688 , 151.2093 : 100000");
        assertEquals(-33.8688, value.getLat(), 1e-9);
        assertEquals(151.2093, value.getLon(), 1e-9);
        assertEquals(100000, value.getRadius());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "50.97:500                 | search.geo.point-invalid",
            "50,97;11,01:500           | search.geo.point-invalid",
            "abc,def                   | search.geo.point-invalid",
            "95,11:500                 | search.geo.point-out-of-range",
            "50,181                    | search.geo.point-out-of-range",
            "50.972,11.0117:0.5        | search.geo.radius-invalid",
            "50.972,11.0117:-1         | search.geo.radius-invalid",
            "50.972,11.0117:0          | search.geo.radius-invalid",
            "50.972,11.0117:2km        | search.geo.radius-invalid",
            "50.972,11.0117:           | search.geo.radius-invalid",
            "50.972,11.0117:500000     | search.geo.radius-too-large",
            "50.972,11.0117:99999999999999999999 | search.geo.radius-too-large",
    })
    void invalidGetInput(String input, String expectedErrorCode) {
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse(input));
        assertEquals(expectedErrorCode, e.getErrorCode());
        assertNotNull(e.getMessage());
    }

    @Test
    void radiusErrorMessageNamesValueAndFormat() {
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse("50.972,11.0117:2km"));
        assertEquals("The radius must be an integer in meters between 1 and 100000, got: 2km", e.getMessage());
    }

    @Test
    void emptyGetValueIsPointMissing() {
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse(""));
        assertEquals(GeoSearchException.POINT_MISSING, e.getErrorCode());
    }

    @Test
    void parsePostPointWithLon() {
        GeoFilterValue value = GeoFilterParser.parse(point("lat", 50.972, "lon", 11.0117), 500);
        assertEquals(50.972, value.getLat(), 1e-9);
        assertEquals(11.0117, value.getLon(), 1e-9);
        assertEquals(500, value.getRadius());
    }

    @Test
    void parsePostPointWithLng() {
        GeoFilterValue value = GeoFilterParser.parse(point("lat", 50.972, "lng", 11.0117), null);
        assertEquals(11.0117, value.getLon(), 1e-9);
        assertNull(value.getRadius());
    }

    @Test
    void parsePostPointAsString() {
        GeoFilterValue value = GeoFilterParser.parse("50.972,11.0117", 1000);
        assertEquals(50.972, value.getLat(), 1e-9);
        assertEquals(1000, value.getRadius());
    }

    @Test
    void parsePostGeoJsonPointIsLonLat() {
        Map<String, Object> geoJson = new LinkedHashMap<>();
        geoJson.put("type", "Point");
        geoJson.put("coordinates", Arrays.asList(11.0117, 50.972));
        GeoFilterValue value = GeoFilterParser.parse(geoJson, null);
        assertEquals(50.972, value.getLat(), 1e-9);
        assertEquals(11.0117, value.getLon(), 1e-9);
    }

    @Test
    void parsePostRadiusAsWholeDoubleOrString() {
        assertEquals(500, GeoFilterParser.parse("50,11", 500.0).getRadius());
        assertEquals(500, GeoFilterParser.parse("50,11", "500").getRadius());
    }

    @Test
    void postPointMissing() {
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse(null, 500));
        assertEquals(GeoSearchException.POINT_MISSING, e.getErrorCode());
    }

    @Test
    void postPointAsArrayIsRejected() {
        List<Double> array = Arrays.asList(50.97, 11.01);
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse(array, 500));
        assertEquals(GeoSearchException.POINT_INVALID, e.getErrorCode());
    }

    @Test
    void postPointWithoutLonIsInvalid() {
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse(point("lat", 50.97, "x", 1), 500));
        assertEquals(GeoSearchException.POINT_INVALID, e.getErrorCode());
    }

    @Test
    void postRadiusAsFractionIsInvalid() {
        GeoSearchException e = assertThrows(GeoSearchException.class, () -> GeoFilterParser.parse("50,11", 0.5));
        assertEquals(GeoSearchException.RADIUS_INVALID, e.getErrorCode());
    }

    @Test
    void toStringIsGetShortForm() {
        assertEquals("50.972,11.0117:1000", new GeoFilterValue(50.972, 11.0117, 1000).toString());
        assertEquals("50.972,11.0117", new GeoFilterValue(50.972, 11.0117, null).toString());
    }

    private static Map<String, Object> point(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> point = new LinkedHashMap<>();
        point.put(k1, v1);
        point.put(k2, v2);
        return point;
    }
}
