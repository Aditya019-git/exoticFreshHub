package com.exoticfresh.delivery;

import java.math.BigDecimal;

/**
 * Common delivery orchestration interface (SRS Section 8.1).
 * Swap mock body with real HTTP RestClient calls once provider KYC & API keys are issued.
 */
public interface DeliveryAdapter {

    String providerCode();

    DeliveryQuote getQuote(double pickupLat, double pickupLng,
                           double dropLat, double dropLng,
                           BigDecimal weightKg);

    DeliveryBookingResult createOrder(String orderNumber,
                                      String dropAddress,
                                      String customerName,
                                      String customerPhone,
                                      BigDecimal weightKg,
                                      DeliveryQuote quote,
                                      boolean simulateFailure);

    static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return Math.max(2.0, Math.round(r * c * 10.0) / 10.0);
    }
}
