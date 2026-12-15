package com.exoticfresh.delivery;

import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * Borzo (formerly WeFast) Pune 2-Wheeler Hyperlocal Adapter.
 * Real API: POST https://robot-in.borzodelivery.com/api/business/1.6/calculate-order & /create-order
 */
@Component
public class BorzoDeliveryAdapter implements DeliveryAdapter {

    @Override
    public String providerCode() {
        return "BORZO";
    }

    @Override
    public DeliveryQuote getQuote(double pickupLat, double pickupLng, double dropLat, double dropLng, BigDecimal weightKg) {
        double km = DeliveryAdapter.haversineKm(pickupLat, pickupLng, dropLat, dropLng);
        if (weightKg.compareTo(new BigDecimal("20")) > 0) {
            return new DeliveryQuote("BORZO", "Borzo (WeFast)", false, BigDecimal.ZERO, 0,
                    "2-Wheeler", km, null, "Exceeds 20 kg two-wheeler cap");
        }
        BigDecimal fee = BigDecimal.valueOf(45 + (km * 11.5)).setScale(0, RoundingMode.HALF_UP).setScale(2);
        int eta = (int) Math.round(20 + km * 3.2);
        return new DeliveryQuote("BORZO", "Borzo (WeFast)", true, fee, eta,
                "2-Wheeler Bike", km, "BZ-QT-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(),
                "Fastest for <= 20 kg Pune instant orders");
    }

    @Override
    public DeliveryBookingResult createOrder(String orderNumber, String dropAddress, String customerName,
                                             String customerPhone, BigDecimal weightKg, DeliveryQuote quote, boolean simulateFailure) {
        if (simulateFailure) {
            return new DeliveryBookingResult(false, "BORZO", "Borzo (WeFast)", quote.vehicleType(),
                    quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), null, null,
                    "Simulated Borzo API error: No rider nearby in Pune Market Yard");
        }
        String ref = "BORZO-PNQ-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return new DeliveryBookingResult(true, "BORZO", "Borzo (WeFast)", quote.vehicleType(),
                quote.estimatedFeeInr(), quote.estimatedEtaMinutes(), ref,
                "https://borzodelivery.com/in/track/" + ref, null);
    }
}
