package com.exoticfresh.settings;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "business_settings")
public class BusinessSettings {

    @Id
    private Long id = 1L;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal bulkWeightThresholdKg = new BigDecimal("25.000");

    @Column(nullable = false, length = 30)
    private String wholesaleThresholdMode = "WEIGHT_KG"; // WEIGHT_KG or ITEM_QUANTITY

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal wholesaleMinOrderThreshold = new BigDecimal("20.000");

    @Column(nullable = false)
    private int bulkReviewReminderMinutes = 15;

    @Column(nullable = false)
    private int bulkReviewEscalationMinutes = 30;

    @Column(nullable = false, length = 40)
    private String bulkEscalationPolicy = "ESCALATE_WHATSAPP_OWNER"; // ESCALATE_WHATSAPP_OWNER or AUTO_DISPATCH_EXTERNAL

    @Column(nullable = false, length = 120)
    private String upiVpa = "exoticfresh@upi";

    @Column(nullable = false, length = 120)
    private String businessName = "ExoticFresh Pune";

    @Column(nullable = false, length = 30)
    private String adminWhatsapp = "+919822000001";

    @Column(nullable = false, length = 30)
    private String ownerBackupWhatsapp = "+919822000002";

    @Column(nullable = false, length = 200)
    private String orderingHoursNote = "24/7 ordering enabled; Instant delivery runs 6:00 AM - 9:00 PM Pune IST";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public BigDecimal getBulkWeightThresholdKg() { return bulkWeightThresholdKg; }
    public void setBulkWeightThresholdKg(BigDecimal bulkWeightThresholdKg) { this.bulkWeightThresholdKg = bulkWeightThresholdKg; }

    public String getWholesaleThresholdMode() { return wholesaleThresholdMode; }
    public void setWholesaleThresholdMode(String wholesaleThresholdMode) { this.wholesaleThresholdMode = wholesaleThresholdMode; }

    public BigDecimal getWholesaleMinOrderThreshold() { return wholesaleMinOrderThreshold; }
    public void setWholesaleMinOrderThreshold(BigDecimal wholesaleMinOrderThreshold) { this.wholesaleMinOrderThreshold = wholesaleMinOrderThreshold; }

    public int getBulkReviewReminderMinutes() { return bulkReviewReminderMinutes; }
    public void setBulkReviewReminderMinutes(int bulkReviewReminderMinutes) { this.bulkReviewReminderMinutes = bulkReviewReminderMinutes; }

    public int getBulkReviewEscalationMinutes() { return bulkReviewEscalationMinutes; }
    public void setBulkReviewEscalationMinutes(int bulkReviewEscalationMinutes) { this.bulkReviewEscalationMinutes = bulkReviewEscalationMinutes; }

    public String getBulkEscalationPolicy() { return bulkEscalationPolicy; }
    public void setBulkEscalationPolicy(String bulkEscalationPolicy) { this.bulkEscalationPolicy = bulkEscalationPolicy; }

    public String getUpiVpa() { return upiVpa; }
    public void setUpiVpa(String upiVpa) { this.upiVpa = upiVpa; }

    public String getBusinessName() { return businessName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }

    public String getAdminWhatsapp() { return adminWhatsapp; }
    public void setAdminWhatsapp(String adminWhatsapp) { this.adminWhatsapp = adminWhatsapp; }

    public String getOwnerBackupWhatsapp() { return ownerBackupWhatsapp; }
    public void setOwnerBackupWhatsapp(String ownerBackupWhatsapp) { this.ownerBackupWhatsapp = ownerBackupWhatsapp; }

    public String getOrderingHoursNote() { return orderingHoursNote; }
    public void setOrderingHoursNote(String orderingHoursNote) { this.orderingHoursNote = orderingHoursNote; }
}
