package com.exoticfresh.orders;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder order;

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false, length = 120)
    private String productNameSnapshot;

    @Column(nullable = false, length = 40)
    private String packagingSnapshot;

    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal unitWeightKgSnapshot;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Column(nullable = false)
    private int quantityUnits;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal packMultiplier = BigDecimal.ONE;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal effectiveBaseUnits = BigDecimal.ONE;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal lineWeightKg;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal lineSubtotal;

    @Column(nullable = false)
    private boolean wholesaleEligibleSnapshot;

    @Column(nullable = false)
    private boolean sourcedForNextDay = false;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public CustomerOrder getOrder() { return order; }
    public void setOrder(CustomerOrder order) { this.order = order; }
    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public String getProductNameSnapshot() { return productNameSnapshot; }
    public void setProductNameSnapshot(String productNameSnapshot) { this.productNameSnapshot = productNameSnapshot; }
    public String getPackagingSnapshot() { return packagingSnapshot; }
    public void setPackagingSnapshot(String packagingSnapshot) { this.packagingSnapshot = packagingSnapshot; }
    public BigDecimal getUnitWeightKgSnapshot() { return unitWeightKgSnapshot; }
    public void setUnitWeightKgSnapshot(BigDecimal unitWeightKgSnapshot) { this.unitWeightKgSnapshot = unitWeightKgSnapshot; }
    public BigDecimal getUnitPriceSnapshot() { return unitPriceSnapshot; }
    public void setUnitPriceSnapshot(BigDecimal unitPriceSnapshot) { this.unitPriceSnapshot = unitPriceSnapshot; }
    public int getQuantityUnits() { return quantityUnits; }
    public void setQuantityUnits(int quantityUnits) { this.quantityUnits = quantityUnits; }
    public BigDecimal getPackMultiplier() { return packMultiplier; }
    public void setPackMultiplier(BigDecimal packMultiplier) { this.packMultiplier = packMultiplier; }
    public BigDecimal getEffectiveBaseUnits() { return effectiveBaseUnits; }
    public void setEffectiveBaseUnits(BigDecimal effectiveBaseUnits) { this.effectiveBaseUnits = effectiveBaseUnits; }
    public BigDecimal getLineWeightKg() { return lineWeightKg; }
    public void setLineWeightKg(BigDecimal lineWeightKg) { this.lineWeightKg = lineWeightKg; }
    public BigDecimal getLineSubtotal() { return lineSubtotal; }
    public void setLineSubtotal(BigDecimal lineSubtotal) { this.lineSubtotal = lineSubtotal; }
    public boolean isWholesaleEligibleSnapshot() { return wholesaleEligibleSnapshot; }
    public void setWholesaleEligibleSnapshot(boolean wholesaleEligibleSnapshot) { this.wholesaleEligibleSnapshot = wholesaleEligibleSnapshot; }
    public boolean isSourcedForNextDay() { return sourcedForNextDay; }
    public void setSourcedForNextDay(boolean sourcedForNextDay) { this.sourcedForNextDay = sourcedForNextDay; }
}
