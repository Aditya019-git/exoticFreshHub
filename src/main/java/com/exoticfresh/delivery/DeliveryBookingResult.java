package com.exoticfresh.delivery;

import java.math.BigDecimal;

public record DeliveryBookingResult(
        boolean success,
        String providerCode,
        String providerName,
        String vehicleType,
        BigDecimal finalFeeInr,
        int etaMinutes,
        String bookingReference,
        String trackingUrl,
        String failureReason
) {}
