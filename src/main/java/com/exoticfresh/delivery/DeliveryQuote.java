package com.exoticfresh.delivery;

import java.math.BigDecimal;

public record DeliveryQuote(
        String providerCode,
        String providerName,
        boolean serviceable,
        BigDecimal estimatedFeeInr,
        int estimatedEtaMinutes,
        String vehicleType,
        double distanceKm,
        String quoteReference,
        String note
) {}
