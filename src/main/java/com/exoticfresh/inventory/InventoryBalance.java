package com.exoticfresh.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "inventory_balances", uniqueConstraints = {
        @UniqueConstraint(columnNames = {"warehouse_code", "product_id"})
})
public class InventoryBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "warehouse_code", nullable = false, length = 40)
    private String warehouseCode = "PUNE-MAIN";

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal onHandUnits = BigDecimal.ZERO;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal reservedUnits = BigDecimal.ZERO;

    @Transient
    public BigDecimal getAvailableUnits() {
        return onHandUnits.subtract(reservedUnits);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getWarehouseCode() { return warehouseCode; }
    public void setWarehouseCode(String warehouseCode) { this.warehouseCode = warehouseCode; }

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }

    public BigDecimal getOnHandUnits() { return onHandUnits; }
    public void setOnHandUnits(BigDecimal onHandUnits) { this.onHandUnits = onHandUnits; }

    public BigDecimal getReservedUnits() { return reservedUnits; }
    public void setReservedUnits(BigDecimal reservedUnits) { this.reservedUnits = reservedUnits; }
}
