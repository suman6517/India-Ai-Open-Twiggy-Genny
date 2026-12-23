package com.twiggy.genie.order.dto.response;

import java.math.BigDecimal;

public record OrderAddressSnapshotResponse(
        String label,
        String line1,
        String line2,
        String city,
        String state,
        String postalCode,
        BigDecimal lat,
        BigDecimal lng,
        String contactPhone) {
}
