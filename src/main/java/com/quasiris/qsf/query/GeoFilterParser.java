package com.quasiris.qsf.query;

import com.quasiris.qsf.dto.error.GeoSearchException;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and validates geo filter input.
 * <ul>
 *     <li>GET: {@code f.<field>.geo=lat,lon} or {@code f.<field>.geo=lat,lon:radius}</li>
 *     <li>POST: {@code "point": {"lat": …, "lon": …}} (also {@code lng}, a {@code "lat,lon"} string or a GeoJSON point)
 *     and {@code "radius": 500}</li>
 * </ul>
 * The radius is an integer in meters between 1 and {@link #MAX_RADIUS}. Invalid input is never ignored,
 * it raises a {@link GeoSearchException} (HTTP 400).
 */
public final class GeoFilterParser {

    public static final int MAX_RADIUS = 100_000;

    private static final String NUMBER = "[-+]?\\d+(?:\\.\\d+)?";
    private static final Pattern POINT_PATTERN = Pattern.compile("\\s*(" + NUMBER + ")\\s*,\\s*(" + NUMBER + ")\\s*");
    private static final Pattern RADIUS_PATTERN = Pattern.compile("\\s*\\d+\\s*");

    private GeoFilterParser() {
    }

    /**
     * Parse the GET short form {@code lat,lon[:radius]}.
     */
    public static GeoFilterValue parse(String value) {
        if (value == null || value.isBlank()) {
            throw new GeoSearchException(GeoSearchException.POINT_MISSING,
                    "The geo filter needs a point in the format lat,lon or lat,lon:radius, got an empty value.");
        }
        String pointPart = value;
        String radiusPart = null;
        int colon = value.indexOf(':');
        if (colon >= 0) {
            pointPart = value.substring(0, colon);
            radiusPart = value.substring(colon + 1);
        }
        double[] point = parsePointString(pointPart, value);
        Integer radius = radiusPart == null ? null : parseRadius(radiusPart);
        return new GeoFilterValue(point[0], point[1], radius);
    }

    /**
     * Parse the POST form: point object and optional radius.
     */
    public static GeoFilterValue parse(Object point, Object radius) {
        if (point == null) {
            throw new GeoSearchException(GeoSearchException.POINT_MISSING,
                    "The geo filter needs a point, e.g. \"point\": {\"lat\": 50.972, \"lon\": 11.0117}.");
        }
        double[] latLon = parsePoint(point);
        Integer parsedRadius = radius == null ? null : parseRadius(radius);
        return new GeoFilterValue(latLon[0], latLon[1], parsedRadius);
    }

    /**
     * Parse a point given as object {"lat","lon"}, {"lat","lng"}, GeoJSON point or string "lat,lon".
     * Bare arrays are rejected, because the order (lat,lon or lon,lat) is ambiguous.
     *
     * @return [lat, lon]
     */
    public static double[] parsePoint(Object point) {
        if (point instanceof CharSequence) {
            return parsePointString(point.toString(), point.toString());
        }
        if (point instanceof List) {
            throw new GeoSearchException(GeoSearchException.POINT_INVALID,
                    "The point must not be an array, because the order of latitude and longitude is ambiguous. " +
                            "Use {\"lat\": …, \"lon\": …}, got: " + point);
        }
        if (point instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) point;
            if ("Point".equals(map.get("type")) && map.get("coordinates") instanceof List) {
                List<?> coordinates = (List<?>) map.get("coordinates");
                if (coordinates.size() != 2) {
                    throw invalidPoint(point);
                }
                // GeoJSON order is lon,lat
                return validateRange(toDouble(coordinates.get(1), point), toDouble(coordinates.get(0), point), point);
            }
            Object lat = map.get("lat");
            Object lon = map.containsKey("lon") ? map.get("lon") : map.get("lng");
            if (lat == null || lon == null) {
                throw invalidPoint(point);
            }
            return validateRange(toDouble(lat, point), toDouble(lon, point), point);
        }
        throw invalidPoint(point);
    }

    /**
     * Parse a radius in meters: an integer between 1 and {@link #MAX_RADIUS}.
     */
    public static Integer parseRadius(Object radius) {
        String text = radius.toString();
        if (radius instanceof Number) {
            double d = ((Number) radius).doubleValue();
            if (d != Math.rint(d)) {
                throw invalidRadius(text);
            }
            text = Long.toString((long) d);
        }
        if (!RADIUS_PATTERN.matcher(text).matches()) {
            throw invalidRadius(text);
        }
        long value;
        try {
            value = Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            throw new GeoSearchException(GeoSearchException.RADIUS_TOO_LARGE,
                    "The radius must be at most " + MAX_RADIUS + " meters, got: " + text);
        }
        if (value < 1) {
            throw invalidRadius(text);
        }
        if (value > MAX_RADIUS) {
            throw new GeoSearchException(GeoSearchException.RADIUS_TOO_LARGE,
                    "The radius must be at most " + MAX_RADIUS + " meters, got: " + text);
        }
        return (int) value;
    }

    private static double[] parsePointString(String pointText, Object original) {
        Matcher m = POINT_PATTERN.matcher(pointText);
        if (!m.matches()) {
            throw invalidPoint(original);
        }
        return validateRange(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)), original);
    }

    private static double[] validateRange(double lat, double lon, Object original) {
        if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new GeoSearchException(GeoSearchException.POINT_OUT_OF_RANGE,
                    "The latitude must be between -90 and 90 and the longitude between -180 and 180, got: " + original);
        }
        return new double[]{lat, lon};
    }

    private static double toDouble(Object value, Object original) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof CharSequence) {
            try {
                return Double.parseDouble(value.toString().trim());
            } catch (NumberFormatException e) {
                throw invalidPoint(original);
            }
        }
        throw invalidPoint(original);
    }

    private static GeoSearchException invalidPoint(Object point) {
        return new GeoSearchException(GeoSearchException.POINT_INVALID,
                "The point must be given as lat,lon with a decimal point (e.g. 50.972,11.0117) " +
                        "or as {\"lat\": …, \"lon\": …}, got: " + point);
    }

    private static GeoSearchException invalidRadius(String radius) {
        return new GeoSearchException(GeoSearchException.RADIUS_INVALID,
                "The radius must be an integer in meters between 1 and " + MAX_RADIUS + ", got: " + radius);
    }
}
