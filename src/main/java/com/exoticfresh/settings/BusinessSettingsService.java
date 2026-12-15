package com.exoticfresh.settings;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessSettingsService {

    private final BusinessSettingsRepository repository;

    public BusinessSettingsService(BusinessSettingsRepository repository) {
        this.repository = repository;
    }

    public synchronized BusinessSettings getSettings() {
        return repository.findById(1L).orElseGet(() -> {
            BusinessSettings defaults = new BusinessSettings();
            defaults.setId(1L);
            return repository.saveAndFlush(defaults);
        });
    }

    @Transactional
    public BusinessSettings updateSettings(BusinessSettings updated) {
        BusinessSettings existing = getSettings();
        if (updated.getBulkWeightThresholdKg() != null) {
            existing.setBulkWeightThresholdKg(updated.getBulkWeightThresholdKg());
        }
        if (updated.getWholesaleThresholdMode() != null) {
            existing.setWholesaleThresholdMode(updated.getWholesaleThresholdMode());
        }
        if (updated.getWholesaleMinOrderThreshold() != null) {
            existing.setWholesaleMinOrderThreshold(updated.getWholesaleMinOrderThreshold());
        }
        if (updated.getBulkReviewReminderMinutes() > 0) {
            existing.setBulkReviewReminderMinutes(updated.getBulkReviewReminderMinutes());
        }
        if (updated.getBulkReviewEscalationMinutes() > 0) {
            existing.setBulkReviewEscalationMinutes(updated.getBulkReviewEscalationMinutes());
        }
        if (updated.getBulkEscalationPolicy() != null) {
            existing.setBulkEscalationPolicy(updated.getBulkEscalationPolicy());
        }
        if (updated.getUpiVpa() != null && !updated.getUpiVpa().isBlank()) {
            existing.setUpiVpa(updated.getUpiVpa().trim());
        }
        if (updated.getAdminWhatsapp() != null && !updated.getAdminWhatsapp().isBlank()) {
            existing.setAdminWhatsapp(updated.getAdminWhatsapp().trim());
        }
        if (updated.getOwnerBackupWhatsapp() != null && !updated.getOwnerBackupWhatsapp().isBlank()) {
            existing.setOwnerBackupWhatsapp(updated.getOwnerBackupWhatsapp().trim());
        }
        if (updated.getOrderingHoursNote() != null && !updated.getOrderingHoursNote().isBlank()) {
            existing.setOrderingHoursNote(updated.getOrderingHoursNote().trim());
        }
        return repository.save(existing);
    }
}
