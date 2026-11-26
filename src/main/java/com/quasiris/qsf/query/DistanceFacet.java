package com.quasiris.qsf.query;

import java.util.ArrayList;
import java.util.List;

/**
 * Facet that counts documents within cumulative distance rings around the reference point of a geo filter.
 * Ring 1000 contains all documents up to 1000 m, including those up to 500 m.
 * The facet ignores the radius of its own geo filter, so the distribution stays visible when a radius is selected.
 * Without a reference point the facet is not computed.
 */
public class DistanceFacet extends Facet {

    public static final String TYPE = "distance";

    /**
     * Id of the geo filter that provides the reference point, e.g. "standort".
     */
    private String geoField;

    /**
     * Ring radii in meters, e.g. [500, 1000, 2000, 5000].
     */
    private List<Integer> rings = new ArrayList<>();

    public DistanceFacet() {
        setType(TYPE);
    }

    public String getGeoField() {
        return geoField;
    }

    public void setGeoField(String geoField) {
        this.geoField = geoField;
    }

    public List<Integer> getRings() {
        return rings;
    }

    public void setRings(List<Integer> rings) {
        this.rings = rings;
    }
}
