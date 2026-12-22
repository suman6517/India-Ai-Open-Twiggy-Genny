package com.twiggy.genie.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class VegTypeConverter implements AttributeConverter<VegType, String> {

    @Override
    public String convertToDatabaseColumn(VegType attribute) {
        return attribute == null ? null : attribute.getDbValue();
    }

    @Override
    public VegType convertToEntityAttribute(String dbData) {
        return dbData == null ? null : VegType.fromDbValue(dbData);
    }
}
