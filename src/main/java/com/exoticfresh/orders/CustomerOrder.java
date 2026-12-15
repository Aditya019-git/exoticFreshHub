package com.exoticfresh.orders;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "customer_orders")
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String orderNumber;

    @Column(nullable = false)
    private Long customerId;

    @Column(nullable = false, length = 120)
    private String customerName;

    @Column(nullable = false, length = 25)
    private String customerPhone;

    @Column(nullable = false, length = 40)
    private String customerCategory;

    @Column(nullable = false, length = 255)
    private String deliveryAddress;

    @Column(nullable = false, length = 80)
    private String puneArea;

    private double dropLat;
    private double dropLng;

    @Column(nullable = false, length = 30)
    private String orderType; // INSTANT or WHOLESALE_NEXT_DAY

    private LocalDate scheduledDeliveryDate;

    @Column(nullable = false, length = 40)
    private String status; // CONFIRMED_AUTO_DISPATCH, PENDING_NEXT_DAY_STOCK, STOCK_CONFIRMED_READY, BULK_DELIVERY_REVIEW, ESCALATED_URGENT, OUT_FOR_DELIVERY, DELIVERED, CANCELLED

    @Column(nullable = false, length = 40)
    private String stockHandlingStatus; // RESERVED_INSTANT, NEXT_DAY_SOURCING_PENDING, NEXT_DAY_STOCK_ADJUSTED, DISPATCHED

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal totalWeightKg = BigDecimal.ZERO;

    @Column(nullable = false)
    private int totalItemUnits = 0;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(length = 160)
    private String appliedDiscountRule;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal deliveryFee = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal balanceDueAmount = BigDecimal.ZERO;

    @Column(nullable = false, length = 30)
    private String paymentStatus; // PAID_FULL_100, ADVANCE_50_PAID, SETTLED_100

    @Column(length = 40)
    private String deliveryMode; // AUTO_EXTERNAL, ADMIN_BULK_REVIEW, INTERNAL_TEAM, EXTERNAL_OVERRIDE

    @Column(length = 80)
    private String deliveryProvider; // BORZO, PORTER, SHADOWFAX, SHIPROCKET_QUICK, INTERNAL_FLEET

    @Column(length = 60)
    private String vehicleType;

    @Column(length = 100)
    private String deliveryBookingRef;

    @Column(length = 255)
    private String deliveryTrackingUrl;

    @Column(length = 40)
    private String deliveryEtaMinutes;

    @Column(length = 400)
    private String adminStockNote;

    @Column(length = 500)
    private String balanceQrUpiUri;

    private Long assignedDriverId;

    @Column(length = 120)
    private String assignedDriverName;

    @Column(length = 30)
    private String assignedDriverPhone;

    @Column(nullable = false)
    private boolean codAllowed = false; // TRUE only when fulfilled by Admin Own Fleet

    @Column(length = 50)
    private String plannedExternalProvider; // e.g., AUTO_EXTERNAL, PORTER, BORZO

    @Column(length = 40)
    private String finalPaymentMethod; // CASH_ON_DELIVERY, UPI_APP, UPI_QR, UPI_ID

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(nullable = false)
    private int escalationLevel = 0;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant updatedAt = Instant.now();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("createdAt ASC")
    private List<OrderStatusHistory> statusHistory = new ArrayList<>();

    public void addItem(OrderItem item) {
        item.setOrder(this);
        this.items.add(item);
    }

    public void addHistory(String statusLabel, String note) {
        OrderStatusHistory h = new OrderStatusHistory();
        h.setOrder(this);
        h.setStatus(statusLabel);
        h.setNote(note);
        this.statusHistory.add(h);
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOrderNumber() { return orderNumber; }
    public void setOrderNumber(String orderNumber) { this.orderNumber = orderNumber; }
    public Long getCustomerId() { return customerId; }
    public void setCustomerId(Long customerId) { this.customerId = customerId; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public String getCustomerCategory() { return customerCategory; }
    public void setCustomerCategory(String customerCategory) { this.customerCategory = customerCategory; }
    public String getDeliveryAddress() { return deliveryAddress; }
    public void setDeliveryAddress(String deliveryAddress) { this.deliveryAddress = deliveryAddress; }
    public String getPuneArea() { return puneArea; }
    public void setPuneArea(String puneArea) { this.puneArea = puneArea; }
    public double getDropLat() { return dropLat; }
    public void setDropLat(double dropLat) { this.dropLat = dropLat; }
    public double getDropLng() { return dropLng; }
    public void setDropLng(double dropLng) { this.dropLng = dropLng; }
    public String getOrderType() { return orderType; }
    public void setOrderType(String orderType) { this.orderType = orderType; }
    public LocalDate getScheduledDeliveryDate() { return scheduledDeliveryDate; }
    public void setScheduledDeliveryDate(LocalDate scheduledDeliveryDate) { this.scheduledDeliveryDate = scheduledDeliveryDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getStockHandlingStatus() { return stockHandlingStatus; }
    public void setStockHandlingStatus(String stockHandlingStatus) { this.stockHandlingStatus = stockHandlingStatus; }
    public BigDecimal getTotalWeightKg() { return totalWeightKg; }
    public void setTotalWeightKg(BigDecimal totalWeightKg) { this.totalWeightKg = totalWeightKg; }
    public int getTotalItemUnits() { return totalItemUnits; }
    public void setTotalItemUnits(int totalItemUnits) { this.totalItemUnits = totalItemUnits; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
    public BigDecimal getDiscountPercent() { return discountPercent; }
    public void setDiscountPercent(BigDecimal discountPercent) { this.discountPercent = discountPercent; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public String getAppliedDiscountRule() { return appliedDiscountRule; }
    public void setAppliedDiscountRule(String appliedDiscountRule) { this.appliedDiscountRule = appliedDiscountRule; }
    public BigDecimal getDeliveryFee() { return deliveryFee; }
    public void setDeliveryFee(BigDecimal deliveryFee) { this.deliveryFee = deliveryFee; }
    public BigDecimal getGrandTotal() { return grandTotal; }
    public void setGrandTotal(BigDecimal grandTotal) { this.grandTotal = grandTotal; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public BigDecimal getBalanceDueAmount() { return balanceDueAmount; }
    public void setBalanceDueAmount(BigDecimal balanceDueAmount) { this.balanceDueAmount = balanceDueAmount; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }
    public String getDeliveryMode() { return deliveryMode; }
    public void setDeliveryMode(String deliveryMode) { this.deliveryMode = deliveryMode; }
    public String getDeliveryProvider() { return deliveryProvider; }
    public void setDeliveryProvider(String deliveryProvider) { this.deliveryProvider = deliveryProvider; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getDeliveryBookingRef() { return deliveryBookingRef; }
    public void setDeliveryBookingRef(String deliveryBookingRef) { this.deliveryBookingRef = deliveryBookingRef; }
    public String getDeliveryTrackingUrl() { return deliveryTrackingUrl; }
    public void setDeliveryTrackingUrl(String deliveryTrackingUrl) { this.deliveryTrackingUrl = deliveryTrackingUrl; }
    public String getDeliveryEtaMinutes() { return deliveryEtaMinutes; }
    public void setDeliveryEtaMinutes(String deliveryEtaMinutes) { this.deliveryEtaMinutes = deliveryEtaMinutes; }
    public String getAdminStockNote() { return adminStockNote; }
    public void setAdminStockNote(String adminStockNote) { this.adminStockNote = adminStockNote; }
    public String getBalanceQrUpiUri() { return balanceQrUpiUri; }
    public void setBalanceQrUpiUri(String balanceQrUpiUri) { this.balanceQrUpiUri = balanceQrUpiUri; }
    public Long getAssignedDriverId() { return assignedDriverId; }
    public void setAssignedDriverId(Long assignedDriverId) { this.assignedDriverId = assignedDriverId; }
    public String getAssignedDriverName() { return assignedDriverName; }
    public void setAssignedDriverName(String assignedDriverName) { this.assignedDriverName = assignedDriverName; }
    public String getAssignedDriverPhone() { return assignedDriverPhone; }
    public void setAssignedDriverPhone(String assignedDriverPhone) { this.assignedDriverPhone = assignedDriverPhone; }
    public boolean isCodAllowed() { return codAllowed; }
    public void setCodAllowed(boolean codAllowed) { this.codAllowed = codAllowed; }
    public String getPlannedExternalProvider() { return plannedExternalProvider; }
    public void setPlannedExternalProvider(String plannedExternalProvider) { this.plannedExternalProvider = plannedExternalProvider; }
    public String getFinalPaymentMethod() { return finalPaymentMethod; }
    public void setFinalPaymentMethod(String finalPaymentMethod) { this.finalPaymentMethod = finalPaymentMethod; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public void setRefundedAmount(BigDecimal refundedAmount) { this.refundedAmount = refundedAmount; }
    public int getEscalationLevel() { return escalationLevel; }
    public void setEscalationLevel(int escalationLevel) { this.escalationLevel = escalationLevel; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public List<OrderItem> getItems() { return items; }
    public void setItems(List<OrderItem> items) { this.items = items; }
    public List<OrderStatusHistory> getStatusHistory() { return statusHistory; }
    public void setStatusHistory(List<OrderStatusHistory> statusHistory) { this.statusHistory = statusHistory; }
}
