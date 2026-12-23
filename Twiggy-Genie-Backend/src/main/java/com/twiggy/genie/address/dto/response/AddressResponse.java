package com.twiggy.genie.address.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

public record AddressResponse(
        UUID id,
        String label,
        String line1,
        String line2,
        String city,
        String state,
        String postalCode,
        BigDecimal lat,
        BigDecimal lng,
        String contactPhone,
        boolean isDefault) {
}
