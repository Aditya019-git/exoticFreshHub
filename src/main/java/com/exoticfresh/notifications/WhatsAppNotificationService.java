package com.exoticfresh.notifications;

import com.exoticfresh.settings.BusinessSettings;
import com.exoticfresh.settings.BusinessSettingsService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Prototype adapter for Meta WhatsApp Cloud API (direct integration — no BSP monthly fees).
 * In production, replace log persistence with an HTTP POST to:
 *   https://graph.facebook.com/v21.0/{PHONE_NUMBER_ID}/messages
 * using your Meta Permanent System User Access Token.
 */
@Service
public class WhatsAppNotificationService {

    private final WhatsAppMessageRepository repository;
    private final BusinessSettingsService settingsService;

    public WhatsAppNotificationService(WhatsAppMessageRepository repository,
                                       BusinessSettingsService settingsService) {
        this.repository = repository;
        this.settingsService = settingsService;
    }

    public WhatsAppMessageLog sendToCustomer(String phone, String category, String orderNumber, String message) {
        return record(phone, "CUSTOMER", category, orderNumber, message);
    }

    public WhatsAppMessageLog sendToAdmin(String category, String orderNumber, String message) {
        BusinessSettings settings = settingsService.getSettings();
        return record(settings.getAdminWhatsapp(), "ADMIN", category, orderNumber, message);
    }

    public WhatsAppMessageLog sendToOwnerBackup(String category, String orderNumber, String message) {
        BusinessSettings settings = settingsService.getSettings();
        return record(settings.getOwnerBackupWhatsapp(), "OWNER_BACKUP", category, orderNumber, message);
    }

    private WhatsAppMessageLog record(String phone, String role, String category, String orderNumber, String message) {
        WhatsAppMessageLog log = new WhatsAppMessageLog();
        log.setRecipientPhone(phone);
        log.setRecipientRole(role);
        log.setTemplateCategory(category);
        log.setRelatedOrderNumber(orderNumber);
        log.setMessageBody(message);
        log.setEstimatedCostInr(estimateIndiaMetaCost(category));
        return repository.save(log);
    }

    private String estimateIndiaMetaCost(String category) {
        return switch (category) {
            case "MARKETING_PROMO" -> "₹1.02 (₹0.86 + 18% GST)";
            case "SERVICE_REPLY" -> "₹0.00 (Free 1,000/mo pool)";
            default -> "₹0.14 (₹0.115 + 18% GST)"; // Authentication & Utility templates in India
        };
    }

    public List<WhatsAppMessageLog> getRecentMessages() {
        return repository.findTop60ByOrderBySentAtDesc();
    }
}
