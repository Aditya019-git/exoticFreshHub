package com.exoticfresh.delivery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

@Service
public class DeliveryOrchestratorService {

    private final Map<String, DeliveryAdapter> adapters = new HashMap<>();
    private final DeliveryProviderConfigRepository configRepo;

    @Value("${exoticfresh.warehouse-lat:18.4910}")
    private double warehouseLat;

    @Value("${exoticfresh.warehouse-lng:73.8685}")
    private double warehouseLng;

    public DeliveryOrchestratorService(List<DeliveryAdapter> adapterList,
                                       DeliveryProviderConfigRepository configRepo) {
        for (DeliveryAdapter adapter : adapterList) {
            adapters.put(adapter.providerCode(), adapter);
        }
        this.configRepo = configRepo;
    }

    public List<DeliveryProviderConfig> listProviders() {
        return configRepo.findAllByOrderByPriorityOrderAsc();
    }

    public DeliveryProviderConfig updateProvider(Long id, boolean enabled, boolean simulateFailure, int priorityOrder) {
        DeliveryProviderConfig cfg = configRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Delivery provider not found: " + id));
        cfg.setEnabled(enabled);
        cfg.setSimulateFailure(simulateFailure);
        cfg.setPriorityOrder(priorityOrder);
        return configRepo.save(cfg);
    }

    public List<DeliveryQuote> estimateAllQuotes(double dropLat, double dropLng, BigDecimal weightKg, boolean includeInternal) {
        List<DeliveryQuote> quotes = new ArrayList<>();
        for (DeliveryProviderConfig cfg : configRepo.findAllByOrderByPriorityOrderAsc()) {
            if (!cfg.isEnabled()) continue;
            if (!includeInternal && "INTERNAL_FLEET".equals(cfg.getProviderCode())) continue;
            DeliveryAdapter adapter = adapters.get(cfg.getProviderCode());
            if (adapter != null) {
                quotes.add(adapter.getQuote(warehouseLat, warehouseLng, dropLat, dropLng, weightKg));
            }
        }
        return quotes;
    }

    /**
     * Automatic external booking with failover/retry across enabled external providers (FR-048 to FR-051).
     */
    public AutoDispatchOutcome autoBookBestExternal(String orderNumber, String dropAddress,
                                                    double dropLat, double dropLng,
                                                    String customerName, String customerPhone,
                                                    BigDecimal weightKg) {
        List<String> attemptLogs = new ArrayList<>();
        List<DeliveryProviderConfig> configs = configRepo.findAllByOrderByPriorityOrderAsc();

        // Gather serviceable quotes sorted by lowest fee then ETA
        record Candidate(DeliveryProviderConfig config, DeliveryAdapter adapter, DeliveryQuote quote) {}
        List<Candidate> candidates = new ArrayList<>();

        for (DeliveryProviderConfig cfg : configs) {
            if (!cfg.isEnabled() || "INTERNAL_FLEET".equals(cfg.getProviderCode())) continue;
            DeliveryAdapter adapter = adapters.get(cfg.getProviderCode());
            if (adapter == null) continue;
            DeliveryQuote q = adapter.getQuote(warehouseLat, warehouseLng, dropLat, dropLng, weightKg);
            if (q.serviceable()) {
                candidates.add(new Candidate(cfg, adapter, q));
            } else {
                attemptLogs.add(cfg.getDisplayName() + " skipped: " + q.note());
            }
        }

        candidates.sort(Comparator
                .comparing((Candidate c) -> c.quote().estimatedFeeInr())
                .thenComparingInt(c -> c.quote().estimatedEtaMinutes()));

        for (Candidate c : candidates) {
            DeliveryBookingResult res = c.adapter().createOrder(
                    orderNumber, dropAddress, customerName, customerPhone, weightKg,
                    c.quote(), c.config().isSimulateFailure());
            if (res.success()) {
                attemptLogs.add("SUCCESS booked with " + res.providerName() + " (" + res.vehicleType() +
                        ", ₹" + res.finalFeeInr() + ", ETA ~" + res.etaMinutes() + " min, Ref: " + res.bookingReference() + ")");
                return new AutoDispatchOutcome(true, res, attemptLogs);
            } else {
                attemptLogs.add("RETRYING -> " + c.config().getDisplayName() + " failed: " + res.failureReason());
            }
        }

        return new AutoDispatchOutcome(false, null, attemptLogs);
    }

    public DeliveryBookingResult bookSpecificProvider(String providerCode, String orderNumber, String dropAddress,
                                                      double dropLat, double dropLng,
                                                      String customerName, String customerPhone, BigDecimal weightKg) {
        DeliveryAdapter adapter = adapters.get(providerCode);
        if (adapter == null) {
            throw new IllegalArgumentException("Unknown delivery provider: " + providerCode);
        }
        DeliveryProviderConfig cfg = configRepo.findByProviderCode(providerCode).orElse(null);
        boolean simFail = cfg != null && cfg.isSimulateFailure() && !"INTERNAL_FLEET".equals(providerCode);
        DeliveryQuote quote = adapter.getQuote(warehouseLat, warehouseLng, dropLat, dropLng, weightKg);
        if (!quote.serviceable()) {
            throw new IllegalStateException(quote.providerName() + " cannot service this shipment: " + quote.note());
        }
        return adapter.createOrder(orderNumber, dropAddress, customerName, customerPhone, weightKg, quote, simFail);
    }

    public record AutoDispatchOutcome(boolean booked, DeliveryBookingResult booking, List<String> attemptLogs) {}
}
