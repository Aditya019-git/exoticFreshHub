package com.exoticfresh.notifications;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "whatsapp_messages")
public class WhatsAppMessageLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String recipientPhone;

    @Column(nullable = false, length = 60)
    private String recipientRole; // CUSTOMER, ADMIN, OWNER_BACKUP

    @Column(nullable = false, length = 50)
    private String templateCategory; // AUTHENTICATION_OTP, UTILITY_ORDER, UTILITY_ADMIN_ALERT, ESCALATION_ALERT, PAYMENT_QR

    @Column(nullable = false, length = 1000)
    private String messageBody;

    @Column(length = 40)
    private String relatedOrderNumber;

    @Column(nullable = false, length = 30)
    private String estimatedCostInr; // e.g., "₹0.14 (incl. GST)" or "₹0.00 (Free Service)"

    @Column(nullable = false)
    private Instant sentAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRecipientPhone() { return recipientPhone; }
    public void setRecipientPhone(String recipientPhone) { this.recipientPhone = recipientPhone; }
    public String getRecipientRole() { return recipientRole; }
    public void setRecipientRole(String recipientRole) { this.recipientRole = recipientRole; }
    public String getTemplateCategory() { return templateCategory; }
    public void setTemplateCategory(String templateCategory) { this.templateCategory = templateCategory; }
    public String getMessageBody() { return messageBody; }
    public void setMessageBody(String messageBody) { this.messageBody = messageBody; }
    public String getRelatedOrderNumber() { return relatedOrderNumber; }
    public void setRelatedOrderNumber(String relatedOrderNumber) { this.relatedOrderNumber = relatedOrderNumber; }
    public String getEstimatedCostInr() { return estimatedCostInr; }
    public void setEstimatedCostInr(String estimatedCostInr) { this.estimatedCostInr = estimatedCostInr; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
}
