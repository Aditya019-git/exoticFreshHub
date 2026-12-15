package com.exoticfresh.delivery;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Shiprocket Quick (Aggregator API covering Porter, Borzo, Ola, Rapido, Shadowfax under one KYC!).
 */
@Component
public class ShiprocketQuickAdapter implements DeliveryAdapter {

    @Override
    public String providerCode() {
        return "SHIPROCKET_QUICK";
    }

    @Override
    public DeliveryQuote getQuote(double pickupLat, double pickupLng, double dropLat, double dropLng, BigDecimal weightKg) {
        double km = DeliveryAdapter.haversineKm(pickupLat, pickupLng, dropLat, dropLng);
        if (weightKg.compareTo(new BigDecimal("25")) > 0) {
            return new DeliveryQuote("SHIPROCKET_QUICK", "Shiprocket Quick", false, BigDecimal.ZERO, 0,
                    "Aggregator 2W", km, null, "Exceeds 25 kg Quick hyperlocal cap");
        }
        BigDecimal fee = BigDecimal.valueOf(52 + km * 10.5).setScale(0, RoundingMode.HALF_UP).setScale(2);
        int eta = (int) Math.round(24 + km * 3.3);
        return new DeliveryQuote("SHIPROCKET_QUICK", "Shiprocket Quick", true, fee, eta,
                "2-Wheeler (Auto-Aggregator)", km, "SRQ-QT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(),
                "Single API key aggregating Borzo/Porter/Ola/Shadowfax");
    }

    @Override
    public DeliveryBookingResult createOrder(String orderNumber, String dropAddress, String customerName,
                                             String customerPhone, BigDecimal weightKg, DeliveryQuote quote, boolean simulateFailure) {
        if (simulateFailure) {
            return new DeliveryBookingResult(false, "SHIPROCKET_QUICK", "Shiprocket Quick", quote.vehicleType(),
                    quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), null, null,
                    "Simulated Shiprocket Quick API error: Upstream fleet unavailable");
        }
        String ref = "SRQ-PNQ-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return new DeliveryBookingResult(true, "SHIPROCKET_QUICK", "Shiprocket Quick", quote.vehicleType(),
                quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), ref,
                "https://shiprocket.co/tracking/" + ref, null);
    }
}
