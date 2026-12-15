package com.exoticfresh.inventory;

import com.exoticfresh.catalogue.Product;
import com.exoticfresh.catalogue.ProductRepository;
import com.exoticfresh.identity.AppUser;
import com.exoticfresh.notifications.WhatsAppNotificationService;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
public class InventoryService {

    public static final String DEFAULT_WAREHOUSE = "PUNE-MAIN";

    private final InventoryBalanceRepository balanceRepo;
    private final StockReservationRepository reservationRepo;
    private final StockMovementRepository movementRepo;
    private final StockNotificationRepository notificationRepo;
    private final ProductRepository productRepo;
    private final WhatsAppNotificationService whatsAppService;
    private final EntityManager entityManager;

    public InventoryService(InventoryBalanceRepository balanceRepo,
                            StockReservationRepository reservationRepo,
                            StockMovementRepository movementRepo,
                            StockNotificationRepository notificationRepo,
                            ProductRepository productRepo,
                            WhatsAppNotificationService whatsAppService,
                            EntityManager entityManager) {
        this.balanceRepo = balanceRepo;
        this.reservationRepo = reservationRepo;
        this.movementRepo = movementRepo;
        this.notificationRepo = notificationRepo;
        this.productRepo = productRepo;
        this.whatsAppService = whatsAppService;
        this.entityManager = entityManager;
    }

    public InventoryBalance getBalance(Long productId) {
        return balanceRepo.findByWarehouseCodeAndProductId(DEFAULT_WAREHOUSE, productId)
                .orElseGet(() -> {
                    InventoryBalance b = new InventoryBalance();
                    b.setWarehouseCode(DEFAULT_WAREHOUSE);
                    b.setProductId(productId);
                    b.setOnHandUnits(BigDecimal.ZERO);
                    b.setReservedUnits(BigDecimal.ZERO);
                    return balanceRepo.save(b);
                });
    }

    @Transactional
    public void reserveAtomicallyOrThrow(Long orderId, Long productId, BigDecimal qty, String status) {
        int updated = balanceRepo.tryReserveAtomically(DEFAULT_WAREHOUSE, productId, qty);
        if (updated == 0) {
            Product p = productRepo.findById(productId).orElse(null);
            String name = p != null ? p.getName() : ("Product #" + productId);
            InventoryBalance bal = getBalance(productId);
            throw new IllegalStateException("Only " + bal.getAvailableUnits().stripTrailingZeros().toPlainString()
                    + " available right now for " + name + ". Please reduce quantity or pre-book it for tomorrow.");
        }
        StockReservation r = new StockReservation();
        r.setOrderId(orderId);
        r.setProductId(productId);
        r.setWarehouseCode(DEFAULT_WAREHOUSE);
        r.setQuantityUnits(qty);
        r.setStatus(status);
        reservationRepo.save(r);
    }

    @Transactional
    public void recordNextDaySourcingReservation(Long orderId, Long productId, BigDecimal qty) {
        StockReservation r = new StockReservation();
        r.setOrderId(orderId);
        r.setProductId(productId);
        r.setWarehouseCode(DEFAULT_WAREHOUSE);
        r.setQuantityUnits(qty);
        r.setStatus("NEXT_DAY_SOURCING");
        reservationRepo.save(r);
    }

    @Transactional
    public void consumeOnDispatch(Long orderId, String orderNumber) {
        List<StockReservation> reservations = reservationRepo.findByOrderId(orderId);
        for (StockReservation r : reservations) {
            if ("TEMPORARY".equals(r.getStatus()) || "CONFIRMED".equals(r.getStatus())) {
                balanceRepo.consumeOnDispatchAtomically(r.getWarehouseCode(), r.getProductId(), r.getQuantityUnits());
                r.setStatus("CONSUMED");
                reservationRepo.save(r);
                logMovement(r.getProductId(), "DISPATCH", r.getQuantityUnits().negate(),
                        "Dispatched against order " + orderNumber);
            } else if ("NEXT_DAY_SOURCING".equals(r.getStatus())) {
                InventoryBalance bal = getBalance(r.getProductId());
                if (bal.getAvailableUnits().compareTo(r.getQuantityUnits()) >= 0) {
                    balanceRepo.adjustOnHandAtomically(r.getWarehouseCode(), r.getProductId(), r.getQuantityUnits().negate());
                }
                r.setStatus("CONSUMED");
                reservationRepo.save(r);
                logMovement(r.getProductId(), "DISPATCH", r.getQuantityUnits().negate(),
                        "Next-day pre-booking dispatched for " + orderNumber);
            }
        }
    }

    @Transactional
    public void releaseReservationsForOrder(Long orderId) {
        List<StockReservation> reservations = reservationRepo.findByOrderId(orderId);
        for (StockReservation r : reservations) {
            if ("TEMPORARY".equals(r.getStatus()) || "CONFIRMED".equals(r.getStatus())) {
                balanceRepo.releaseReservedAtomically(r.getWarehouseCode(), r.getProductId(), r.getQuantityUnits());
                r.setStatus("RELEASED");
                reservationRepo.save(r);
            } else if ("NEXT_DAY_SOURCING".equals(r.getStatus())) {
                r.setStatus("RELEASED");
                reservationRepo.save(r);
            }
        }
    }

    @Transactional
    public InventoryBalance recordFarmerReceipt(Long productId, BigDecimal qty, String note) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Receipt quantity must be positive.");
        }
        InventoryBalance bal = getBalance(productId);
        balanceRepo.adjustOnHandAtomically(DEFAULT_WAREHOUSE, productId, qty);
        entityManager.refresh(bal);
        logMovement(productId, "FARMER_RECEIPT", qty, note != null && !note.isBlank() ? note : "Fresh arrival from farm");

        if (bal.getAvailableUnits().compareTo(BigDecimal.ZERO) > 0) {
            notifyBackInStockSubscribers(productId);
        }
        return bal;
    }

    @Transactional
    public InventoryBalance recordWastage(Long productId, BigDecimal qty, String note) {
        if (qty == null || qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Wastage quantity must be positive.");
        }
        InventoryBalance bal = getBalance(productId);
        int updated = balanceRepo.adjustOnHandAtomically(DEFAULT_WAREHOUSE, productId, qty.negate());
        if (updated == 0) {
            throw new IllegalStateException("Cannot log wastage greater than available unreserved stock.");
        }
        entityManager.refresh(bal);
        logMovement(productId, "WASTAGE", qty.negate(), note != null && !note.isBlank() ? note : "Damaged produce");
        return bal;
    }

    @Transactional
    public StockNotificationSubscription subscribeBackInStock(Long productId, AppUser user) {
        Product p = productRepo.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Product not found."));
        return notificationRepo.findByProductIdAndUserIdAndNotifiedFalse(productId, user.getId())
                .orElseGet(() -> {
                    StockNotificationSubscription sub = new StockNotificationSubscription();
                    sub.setProductId(p.getId());
                    sub.setUserId(user.getId());
                    sub.setPhone(user.getPhone());
                    sub.setCustomerName(user.getFullName());
                    sub.setNotified(false);
                    return notificationRepo.save(sub);
                });
    }

    public List<Long> listMyPendingAlertProductIds(Long userId) {
        return notificationRepo.findByUserIdAndNotifiedFalse(userId)
                .stream()
                .map(StockNotificationSubscription::getProductId)
                .toList();
    }

    private void notifyBackInStockSubscribers(Long productId) {
        List<StockNotificationSubscription> waiting = notificationRepo.findByProductIdAndNotifiedFalse(productId);
        if (waiting.isEmpty()) return;

        Product p = productRepo.findById(productId).orElse(null);
        String name = p != null ? p.getName() : "Fresh produce";
        Instant now = Instant.now();

        for (StockNotificationSubscription sub : waiting) {
            sub.setNotified(true);
            sub.setNotifiedAt(now);
            notificationRepo.save(sub);
            whatsAppService.sendToCustomer(
                    sub.getPhone(),
                    "UTILITY_ORDER",
                    null,
                    "Back in Stock! Fresh " + name + " has just arrived at ExoticFresh Pune. Order now for instant delivery!"
            );
        }
    }

    public List<StockMovement> recentMovements() {
        return movementRepo.findTop50ByOrderByCreatedAtDesc();
    }

    private void logMovement(Long productId, String type, BigDecimal delta, String note) {
        Product p = productRepo.findById(productId).orElse(null);
        StockMovement m = new StockMovement();
        m.setProductId(productId);
        m.setProductName(p != null ? p.getName() : "Product #" + productId);
        m.setMovementType(type);
        m.setDeltaUnits(delta);
        m.setNote(note);
        movementRepo.save(m);
    }
}
