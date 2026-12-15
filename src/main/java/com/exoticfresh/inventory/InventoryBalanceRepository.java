package com.exoticfresh.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface InventoryBalanceRepository extends JpaRepository<InventoryBalance, Long> {

    Optional<InventoryBalance> findByWarehouseCodeAndProductId(String warehouseCode, Long productId);
    List<InventoryBalance> findByWarehouseCodeOrderByProductIdAsc(String warehouseCode);

    /**
     * Atomic conditional update guaranteeing zero negative available stock even under concurrent checkouts (FR-030).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE InventoryBalance b SET b.reservedUnits = b.reservedUnits + :qty " +
           "WHERE b.warehouseCode = :wh AND b.productId = :pid AND (b.onHandUnits - b.reservedUnits) >= :qty")
    int tryReserveAtomically(@Param("wh") String warehouseCode,
                             @Param("pid") Long productId,
                             @Param("qty") BigDecimal qty);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE InventoryBalance b SET b.reservedUnits = b.reservedUnits - :qty " +
           "WHERE b.warehouseCode = :wh AND b.productId = :pid AND b.reservedUnits >= :qty")
    int releaseReservedAtomically(@Param("wh") String warehouseCode,
                                  @Param("pid") Long productId,
                                  @Param("qty") BigDecimal qty);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE InventoryBalance b SET b.onHandUnits = b.onHandUnits - :qty, b.reservedUnits = b.reservedUnits - :qty " +
           "WHERE b.warehouseCode = :wh AND b.productId = :pid AND b.onHandUnits >= :qty AND b.reservedUnits >= :qty")
    int consumeOnDispatchAtomically(@Param("wh") String warehouseCode,
                                    @Param("pid") Long productId,
                                    @Param("qty") BigDecimal qty);

    @Modifying(flushAutomatically = true)
    @Query("UPDATE InventoryBalance b SET b.onHandUnits = b.onHandUnits + :delta " +
           "WHERE b.warehouseCode = :wh AND b.productId = :pid AND (b.onHandUnits + :delta) >= b.reservedUnits")
    int adjustOnHandAtomically(@Param("wh") String warehouseCode,
                               @Param("pid") Long productId,
                               @Param("delta") BigDecimal delta);
}
