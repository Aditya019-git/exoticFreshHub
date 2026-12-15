package com.exoticfresh.delivery;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * ExoticFresh Internal Delivery Team Adapter (for bulk wholesale & own-van runs).
 */
@Component
public class InternalFleetAdapter implements DeliveryAdapter {

    @Override
    public String providerCode() {
        return "INTERNAL_FLEET";
    }

    @Override
    public DeliveryQuote getQuote(double pickupLat, double pickupLng, double dropLat, double dropLng, BigDecimal weightKg) {
        double km = DeliveryAdapter.haversineKm(pickupLat, pickupLng, dropLat, dropLng);
        return new DeliveryQuote("INTERNAL_FLEET", "ExoticFresh Own Team", true, BigDecimal.ZERO, 60,
                "Own Chilled Tempo / Delivery Team", km, "INT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(),
                "Zero external partner fee — ideal for bulk wholesale orders");
    }

    @Override
    public DeliveryBookingResult createOrder(String orderNumber, String dropAddress, String customerName,
                                             String customerPhone, BigDecimal weightKg, DeliveryQuote quote, boolean simulateFailure) {
        String ref = "EF-OWN-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return new DeliveryBookingResult(true, "INTERNAL_FLEET", "ExoticFresh Own Team",
                "Own Delivery Team / Van", BigDecimal.ZERO, 60, ref, null, null);
    }
}
