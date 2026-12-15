package com.exoticfresh.delivery;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Porter Enterprise API Adapter (2W, 3-Wheeler Ape, Tata Ace / Mini-Truck in Pune).
 * Real API: POST https://pfe-apigw.porter.in/v1/get_quote & /v1/orders/create
 */
@Component
public class PorterDeliveryAdapter implements DeliveryAdapter {

    @Override
    public String providerCode() {
        return "PORTER";
    }

    @Override
    public DeliveryQuote getQuote(double pickupLat, double pickupLng, double dropLat, double dropLng, BigDecimal weightKg) {
        double km = DeliveryAdapter.haversineKm(pickupLat, pickupLng, dropLat, dropLng);
        String vehicle;
        BigDecimal fee;
        int eta;
        if (weightKg.compareTo(new BigDecimal("20")) <= 0) {
            vehicle = "Porter 2-Wheeler";
            fee = BigDecimal.valueOf(50 + km * 12.0).setScale(0, RoundingMode.HALF_UP).setScale(2);
            eta = (int) Math.round(22 + km * 3.4);
        } else if (weightKg.compareTo(new BigDecimal("250")) <= 0) {
            vehicle = "Porter 3-Wheeler (Ape)";
            fee = BigDecimal.valueOf(180 + km * 22.0).setScale(0, RoundingMode.HALF_UP).setScale(2);
            eta = (int) Math.round(35 + km * 4.0);
        } else {
            vehicle = "Porter Tata Ace (Mini-Truck)";
            fee = BigDecimal.valueOf(320 + km * 28.0).setScale(0, RoundingMode.HALF_UP).setScale(2);
            eta = (int) Math.round(45 + km * 4.5);
        }
        return new DeliveryQuote("PORTER", "Porter Pune", true, fee, eta,
                vehicle, km, "PT-QT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(),
                "Supports 2W up to Tata Ace bulk vegetable crates");
    }

    @Override
    public DeliveryBookingResult createOrder(String orderNumber, String dropAddress, String customerName,
                                             String customerPhone, BigDecimal weightKg, DeliveryQuote quote, boolean simulateFailure) {
        if (simulateFailure) {
            return new DeliveryBookingResult(false, "PORTER", "Porter Pune", quote.vehicleType(),
                    quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), null, null,
                    "Simulated Porter API error: Temporary vehicle surge");
        }
        String ref = "PORTER-PNQ-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return new DeliveryBookingResult(true, "PORTER", "Porter Pune", quote.vehicleType(),
                quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), ref,
                "https://porter.in/track/" + ref, null);
    }
}
