package com.quasiris.qsf.config;

import java.io.Serializable;

/**
 * A computed field that holds the distance in meters between a geo field of the hit and the reference point
 * of the geo filter on that field ({@code f.<geoField>.geo=lat,lon[:radius]}).
 * The distance is computed by an Elasticsearch script field with the name of the field and mapped into the
 * document like any other scripted field. Without a reference point the field is not computed.
 */
public class DistanceFieldDTO implements Serializable {

    /**
     * Name of the field in the result document, e.g. "entfernung".
     */
    private String name;

    /**
     * Id of the geo filter that provides the reference point, e.g. "standort".
     */
    private String geoField;

    /**
     * Name of the geo_point field in the index. Defaults to the geo field.
     */
    private String fieldName;

    /**
     * false (default): the distance is returned as a single value; true: as an array.
     */
    private Boolean multiValue = false;

    public DistanceFieldDTO() {
    }

    public DistanceFieldDTO(String name, String geoField, String fieldName) {
        this.name = name;
        this.geoField = geoField;
        this.fieldName = fieldName;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getGeoField() {
        return geoField;
    }

    public void setGeoField(String geoField) {
        this.geoField = geoField;
    }

    public String getFieldName() {
        return fieldName != null ? fieldName : geoField;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public Boolean getMultiValue() {
        return multiValue;
    }

    public void setMultiValue(Boolean multiValue) {
        this.multiValue = multiValue;
    }

    public boolean isMultiValue() {
        return Boolean.TRUE.equals(multiValue);
    }
}
