package com.twiggy.genie.enums;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class AllergenConverter implements AttributeConverter<Allergen, String> {

    @Override
    public String convertToDatabaseColumn(Allergen attribute) {
        return attribute == null ? null : attribute.getDbValue();
    }

    @Override
    public Allergen convertToEntityAttribute(String dbData) {
        return dbData == null ? null : Allergen.fromDbValue(dbData);
    }
}
