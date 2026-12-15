package com.exoticfresh.delivery;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Shadowfax Flash / Hyperlocal API Adapter for Pune.
 */
@Component
public class ShadowfaxDeliveryAdapter implements DeliveryAdapter {

    @Override
    public String providerCode() {
        return "SHADOWFAX";
    }

    @Override
    public DeliveryQuote getQuote(double pickupLat, double pickupLng, double dropLat, double dropLng, BigDecimal weightKg) {
        double km = DeliveryAdapter.haversineKm(pickupLat, pickupLng, dropLat, dropLng);
        if (weightKg.compareTo(new BigDecimal("18")) > 0) {
            return new DeliveryQuote("SHADOWFAX", "Shadowfax Flash", false, BigDecimal.ZERO, 0,
                    "2-Wheeler", km, null, "Exceeds 18 kg Shadowfax bike limit");
        }
        BigDecimal fee = BigDecimal.valueOf(48 + km * 11.0).setScale(0, RoundingMode.HALF_UP).setScale(2);
        int eta = (int) Math.round(25 + km * 3.5);
        return new DeliveryQuote("SHADOWFAX", "Shadowfax Flash", true, fee, eta,
                "2-Wheeler Express", km, "SF-QT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(),
                "Strong Pune grocery & fresh-produce rider density");
    }

    @Override
    public DeliveryBookingResult createOrder(String orderNumber, String dropAddress, String customerName,
                                             String customerPhone, BigDecimal weightKg, DeliveryQuote quote, boolean simulateFailure) {
        if (simulateFailure) {
            return new DeliveryBookingResult(false, "SHADOWFAX", "Shadowfax Flash", quote.vehicleType(),
                    quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), null, null,
                    "Simulated Shadowfax API error: Rider allocation timeout");
        }
        String ref = "SFX-PNQ-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return new DeliveryBookingResult(true, "SHADOWFAX", "Shadowfax Flash", quote.vehicleType(),
                quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), ref,
                "https://tracker.shadowfax.in/" + ref, null);
    }
}
