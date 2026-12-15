package com.exoticfresh.payments;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payment_records")
public class PaymentRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long orderId;

    @Column(nullable = false, length = 40)
    private String orderNumber;

    @Column(nullable = false, unique = true, length = 120)
    private String idempotencyKey;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 40)
    private String paymentPhase; // INSTANT_FULL_100, WHOLESALE_ADVANCE_50, BALANCE_50, REFUND

    @Column(nullable = false, length = 40)
    private String paymentMode; // UPI_GATEWAY, UPI_APP, UPI_QR, UPI_ID, CASH_ON_DELIVERY, UPI_REFUND

    @Column(nullable = false, length = 30)
    private String status; // SUCCESS, REFUNDED

    @Column(length = 120)
    private String gatewayReference;

    private Long collectedByDriverId;

    @Column(length = 120)
    private String collectedByDriverName;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getPaymentPhase() { return paymentPhase; }
    public void setPaymentPhase(String paymentPhase) { this.paymentPhase = paymentPhase; }
    public String getPaymentMode() { return paymentMode; }
    public void setPaymentMode(String paymentMode) { this.paymentMode = paymentMode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getGatewayReference() { return gatewayReference; }
    public void setGatewayReference(String gatewayReference) { this.gatewayReference = gatewayReference; }
    public Long getCollectedByDriverId() { return collectedByDriverId; }
    public void setCollectedByDriverId(Long collectedByDriverId) { this.collectedByDriverId = collectedByDriverId; }
    public String getCollectedByDriverName() { return collectedByDriverName; }
    public void setCollectedByDriverName(String collectedByDriverName) { this.collectedByDriverName = collectedByDriverName; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
