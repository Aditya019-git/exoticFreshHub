package com.exoticfresh.orders;

import com.exoticfresh.catalogue.Product;
import com.exoticfresh.catalogue.ProductRepository;
import com.exoticfresh.delivery.DeliveryBookingResult;
import com.exoticfresh.delivery.DeliveryOrchestratorService;
import com.exoticfresh.delivery.DeliveryQuote;
import com.exoticfresh.identity.*;
import com.exoticfresh.inventory.InventoryBalance;
import com.exoticfresh.inventory.InventoryService;
import com.exoticfresh.notifications.WhatsAppNotificationService;
import com.exoticfresh.payments.PaymentService;
import com.exoticfresh.payments.QrCodeService;
import com.exoticfresh.pricing.PricingService;
import com.exoticfresh.settings.BusinessSettings;
import com.exoticfresh.settings.BusinessSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class OrderService {

    public record PlaceOrderRequest(
            Long addressId,
            String orderType, // INSTANT or WHOLESALE_NEXT_DAY
            List<PricingService.CartLineInput> items
    ) {}

    private static final AtomicInteger ORDER_SEQ = new AtomicInteger(1001);

    private final OrderRepository orderRepo;
    private final ProductRepository productRepo;
    private final UserRepository userRepo;
    private final AddressService addressService;
    private final PricingService pricingService;
    private final InventoryService inventoryService;
    private final DeliveryOrchestratorService deliveryOrchestrator;
    private final PaymentService paymentService;
    private final QrCodeService qrCodeService;
    private final WhatsAppNotificationService whatsAppService;
    private final BusinessSettingsService settingsService;

    public OrderService(OrderRepository orderRepo,
                        ProductRepository productRepo,
                        UserRepository userRepo,
                        AddressService addressService,
                        PricingService pricingService,
                        InventoryService inventoryService,
                        DeliveryOrchestratorService deliveryOrchestrator,
                        PaymentService paymentService,
                        QrCodeService qrCodeService,
                        WhatsAppNotificationService whatsAppService,
                        BusinessSettingsService settingsService) {
        this.orderRepo = orderRepo;
        this.productRepo = productRepo;
        this.userRepo = userRepo;
        this.addressService = addressService;
        this.pricingService = pricingService;
        this.inventoryService = inventoryService;
        this.deliveryOrchestrator = deliveryOrchestrator;
        this.paymentService = paymentService;
        this.qrCodeService = qrCodeService;
        this.whatsAppService = whatsAppService;
        this.settingsService = settingsService;
    }

    @Transactional
    public CustomerOrder placeOrder(AppUser customer, PlaceOrderRequest req) {
        if (!customer.isProfileCompleted()) {
            throw new IllegalStateException("Please complete your profile and delivery address before placing an order.");
        }
        if (req.items() == null || req.items().isEmpty()) {
            throw new IllegalArgumentException("Please add at least one product to your cart.");
        }

        CustomerAddress addr = resolveDeliveryAddress(customer.getId(), req.addressId());
        BusinessSettings settings = settingsService.getSettings();
        String orderType = "WHOLESALE_NEXT_DAY".equalsIgnoreCase(req.orderType()) ? "WHOLESALE_NEXT_DAY" : "INSTANT";

        String area = addr.getArea() != null && !addr.getArea().isBlank() ? addr.getArea() : "Pune";
        double[] fallbackCoords = AuthService.areaCoordinates(area);
        double dropLat = addr.getLatitude() != null ? addr.getLatitude() : fallbackCoords[0];
        double dropLng = addr.getLongitude() != null ? addr.getLongitude() : fallbackCoords[1];

        PricingService.CartPricingSummary pricing = pricingService.evaluateCart(req.items());

        CustomerOrder order = new CustomerOrder();
        order.setOrderNumber("EF-" + ORDER_SEQ.getAndIncrement());
        order.setCustomerId(customer.getId());
        order.setCustomerName(customer.getFullName());
        order.setCustomerPhone(customer.getPhone());
        order.setCustomerCategory("CUSTOMER");
        order.setDeliveryAddress(addr.formattedFullAddress());
        order.setPuneArea(area);
        order.setDropLat(dropLat);
        order.setDropLng(dropLng);
        order.setOrderType(orderType);
        order.setScheduledDeliveryDate("WHOLESALE_NEXT_DAY".equals(orderType) ? LocalDate.now().plusDays(1) : LocalDate.now());
        order.setTotalWeightKg(pricing.totalWeightKg());
        order.setTotalItemUnits(pricing.totalItemUnits());
        order.setSubtotal(pricing.subtotal());
        order.setDiscountPercent(pricing.discountPercent());
        order.setDiscountAmount(pricing.discountAmount());
        order.setAppliedDiscountRule(pricing.appliedRuleName());

        BigDecimal estimatedDeliveryFee = BigDecimal.ZERO;
        if ("INSTANT".equals(orderType)) {
            estimatedDeliveryFee = lowestExternalDeliveryFee(dropLat, dropLng, pricing.totalWeightKg());
        }
        order.setDeliveryFee(estimatedDeliveryFee);
        BigDecimal grandTotal = roundWholeRupee(pricing.netProductTotal().add(estimatedDeliveryFee));
        order.setGrandTotal(grandTotal);

        List<PricingService.MergedProductLine> mergedLines = pricingService.mergeLinesByProduct(req.items());

        for (PricingService.MergedProductLine ml : mergedLines) {
            Product p = ml.product();
            OrderItem oi = new OrderItem();
            oi.setProductId(p.getId());
            oi.setProductNameSnapshot(p.getName());
            oi.setPackagingSnapshot(ml.displayQuantityLabel());
            oi.setPackMultiplier(ml.totalBaseUnits());
            oi.setEffectiveBaseUnits(ml.totalBaseUnits());
            oi.setUnitWeightKgSnapshot(ml.totalWeightKg());
            oi.setUnitPriceSnapshot(p.getBasePrice());
            oi.setQuantityUnits(1);
            oi.setLineWeightKg(ml.totalWeightKg());
            oi.setLineSubtotal(ml.lineSubtotal());
            oi.setWholesaleEligibleSnapshot(p.isWholesaleEligible());
            order.addItem(oi);
        }

        order.setStatus("CREATED");
        order.setStockHandlingStatus("PENDING");
        order.setPaymentStatus("PENDING");
        order = orderRepo.save(order);

        return "INSTANT".equals(orderType)
                ? processInstantOrder(order)
                : processNextDayPreBookingOrder(order, settings);
    }

    private CustomerAddress resolveDeliveryAddress(Long userId, Long addressId) {
        if (addressId != null) {
            return addressService.getUserAddress(userId, addressId);
        }
        List<CustomerAddress> addresses = addressService.listMyAddresses(userId);
        if (addresses.isEmpty()) {
            throw new IllegalStateException("Please add a delivery address before placing an order.");
        }
        return addresses.get(0);
    }

    /**
     * INSTANT ORDER: Strictly in-stock, 100% UPI payment, zero admin approval, auto-dispatched immediately.
     */
    private CustomerOrder processInstantOrder(CustomerOrder order) {
        for (OrderItem item : order.getItems()) {
            inventoryService.reserveAtomicallyOrThrow(
                    order.getId(),
                    item.getProductId(),
                    item.getEffectiveBaseUnits(),
                    "CONFIRMED"
            );
        }
        order.setStockHandlingStatus("RESERVED_INSTANT");

        order.setPaidAmount(order.getGrandTotal());
        order.setBalanceDueAmount(BigDecimal.ZERO.setScale(2));
        order.setPaymentStatus("PAID_FULL_100");
        order.setFinalPaymentMethod("UPI_GATEWAY");
        paymentService.recordPaymentIdempotently(
                order.getId(), order.getOrderNumber(),
                "PAY-INSTANT-" + order.getOrderNumber(),
                order.getGrandTotal(), "INSTANT_FULL_100", "UPI_GATEWAY"
        );
        order.addHistory("PAID_100_AUTO", "100% payment (Rs. " + wholeStr(order.getGrandTotal()) + ") received. Stock confirmed.");

        DeliveryOrchestratorService.AutoDispatchOutcome outcome = deliveryOrchestrator.autoBookBestExternal(
                order.getOrderNumber(), order.getDeliveryAddress(),
                order.getDropLat(), order.getDropLng(),
                order.getCustomerName(), order.getCustomerPhone(),
                order.getTotalWeightKg()
        );

        if (outcome.booked()) {
            DeliveryBookingResult b = outcome.booking();
            order.setDeliveryMode("AUTO_EXTERNAL");
            order.setDeliveryProvider(b.providerCode());
            order.setVehicleType(b.vehicleType());
            order.setDeliveryBookingRef(b.bookingReference());
            order.setDeliveryTrackingUrl(b.trackingUrl());
            order.setDeliveryEtaMinutes(b.etaMinutes() + " mins");
            order.setStatus("OUT_FOR_DELIVERY");

            inventoryService.consumeOnDispatch(order.getId(), order.getOrderNumber());
            order.setStockHandlingStatus("DISPATCHED");
            order.addHistory("AUTO_DISPATCHED", "Dispatched via " + b.providerName() + " (" + b.vehicleType() + ").");

            whatsAppService.sendToCustomer(order.getCustomerPhone(), "UTILITY_ORDER", order.getOrderNumber(),
                    "Order " + order.getOrderNumber() + " confirmed (Rs. " + wholeStr(order.getGrandTotal())
                            + "). Dispatched via " + b.providerName() + " (ETA ~" + b.etaMinutes() + " mins).");
        } else {
            order.setDeliveryMode("ADMIN_REVIEW");
            order.setStatus("READY_FOR_DISPATCH");
            order.addHistory("READY_FOR_DISPATCH", "100% paid. Waiting for delivery assignment.");
            whatsAppService.sendToAdmin("UTILITY_ADMIN_ALERT", order.getOrderNumber(),
                    "Instant Order " + order.getOrderNumber() + " (" + order.getTotalWeightKg() + " kg, 100% paid) needs delivery assignment.");
        }
        return orderRepo.save(order);
    }

    /**
     * NEXT-DAY PRE-BOOKING ORDER:
     * - 50% advance rounded to whole rupees (no awkward .50 fractions!)
     * - Admin decides delivery method once stock is available:
     *   Path 1: Hand over to External Delivery Partner -> customer pays remaining 50% (+ delivery fee) via UPI App/QR/UPI ID
     *           BEFORE dispatch, OR cancels for full refund of first 50% advance!
     *   Path 2: Assign to specific Admin Fleet Driver -> customer gets WhatsApp options: Cash on Delivery (driver marks cash),
     *           UPI App, UPI QR, or UPI ID! Driver's account logs all cash/UPI collections!
     */
    private CustomerOrder processNextDayPreBookingOrder(CustomerOrder order, BusinessSettings settings) {
        boolean needsNextDaySourcing = false;
        for (OrderItem item : order.getItems()) {
            InventoryBalance bal = inventoryService.getBalance(item.getProductId());
            if (bal.getAvailableUnits().compareTo(item.getEffectiveBaseUnits()) >= 0) {
                inventoryService.reserveAtomicallyOrThrow(order.getId(), item.getProductId(), item.getEffectiveBaseUnits(), "CONFIRMED");
                item.setSourcedForNextDay(false);
            } else {
                inventoryService.recordNextDaySourcingReservation(order.getId(), item.getProductId(), item.getEffectiveBaseUnits());
                item.setSourcedForNextDay(true);
                needsNextDaySourcing = true;
            }
        }

        // Round 50% advance cleanly to whole rupees so there are zero paise fractions
        BigDecimal advance50 = roundWholeRupee(order.getGrandTotal().multiply(new BigDecimal("0.50")));
        BigDecimal balance50 = order.getGrandTotal().subtract(advance50).setScale(2, RoundingMode.HALF_UP);

        order.setPaidAmount(advance50);
        order.setBalanceDueAmount(balance50);
        order.setPaymentStatus("ADVANCE_50_PAID");
        order.setCodAllowed(false);

        paymentService.recordPaymentIdempotently(
                order.getId(), order.getOrderNumber(),
                "PAY-ADV50-" + order.getOrderNumber(),
                advance50, "WHOLESALE_ADVANCE_50", "UPI_GATEWAY"
        );

        order.setBalanceQrUpiUri(qrCodeService.buildUpiUri(
                settings.getUpiVpa(), settings.getBusinessName(), balance50, "Balance " + order.getOrderNumber()
        ));

        order.setDeliveryMode("PENDING_ADMIN_DECISION");
        if (needsNextDaySourcing) {
            order.setStockHandlingStatus("NEXT_DAY_SOURCING_PENDING");
            order.setStatus("PENDING_NEXT_DAY_STOCK");
            order.addHistory("PREBOOK_50_PAID", "50% advance (Rs. " + wholeStr(advance50) + ") paid. Awaiting stock confirmation & delivery choice.");
        } else {
            order.setStockHandlingStatus("RESERVED_INSTANT");
            order.setStatus("PENDING_PACKING_CONFIRMATION");
            order.addHistory("PREBOOK_50_PAID", "50% advance (Rs. " + wholeStr(advance50) + ") paid. Admin will assign delivery partner or own fleet driver.");
        }

        whatsAppService.sendToCustomer(order.getCustomerPhone(), "UTILITY_ORDER", order.getOrderNumber(),
                "Pre-Booking " + order.getOrderNumber() + " received for " + order.getScheduledDeliveryDate()
                        + ". 50% Advance Paid: Rs. " + wholeStr(advance50)
                        + ". Remaining balance: Rs. " + wholeStr(balance50)
                        + ". Our team will confirm stock & delivery details on WhatsApp.");

        whatsAppService.sendToAdmin("UTILITY_ADMIN_ALERT", order.getOrderNumber(),
                "New Pre-Booking " + order.getOrderNumber() + " (" + order.getCustomerName() + ", "
                        + order.getTotalWeightKg() + " kg, Advance Rs. " + wholeStr(advance50)
                        + "). Choose External Partner handover or assign an Own Fleet Driver.");

        return orderRepo.save(order);
    }

    /**
     * PATH 1 (Single Button — External Delivery Partner Handover):
     * Admin confirms stock & selects external partner -> adds partner delivery fee (rounded to whole ₹),
     * sets status AWAITING_PARTNER_BALANCE_50, and notifies customer on WhatsApp to:
     *   (a) Pay remaining balance via UPI App / QR / UPI ID for instant dispatch, OR
     *   (b) Cancel & get full refund of first 50% advance.
     */
    @Transactional
    public CustomerOrder confirmPrebookForDeliveryPartner(Long orderId, String providerCode, String adminNote) {
        CustomerOrder order = getOrder(orderId);
        BusinessSettings settings = settingsService.getSettings();
        String chosenProvider = (providerCode != null && !providerCode.isBlank()) ? providerCode : "AUTO_EXTERNAL";
        String note = (adminNote != null && !adminNote.isBlank())
                ? adminNote.trim()
                : "Fresh stock is available & packed! Pay remaining balance via UPI to trigger instant partner delivery, or cancel for a full refund.";

        // Add external partner delivery fee (rounded whole rupees) if not already charged
        if (order.getDeliveryFee().compareTo(BigDecimal.ZERO) == 0) {
            BigDecimal fee = "AUTO_EXTERNAL".equalsIgnoreCase(chosenProvider)
                    ? lowestExternalDeliveryFee(order.getDropLat(), order.getDropLng(), order.getTotalWeightKg())
                    : specificProviderFee(chosenProvider, order.getDropLat(), order.getDropLng(), order.getTotalWeightKg());
            order.setDeliveryFee(fee);
            BigDecimal newGrand = roundWholeRupee(order.getGrandTotal().add(fee));
            order.setGrandTotal(newGrand);
            BigDecimal newBal = newGrand.subtract(order.getPaidAmount()).setScale(2, RoundingMode.HALF_UP);
            order.setBalanceDueAmount(newBal);
            order.setBalanceQrUpiUri(qrCodeService.buildUpiUri(
                    settings.getUpiVpa(), settings.getBusinessName(), newBal, "Balance " + order.getOrderNumber()
            ));
        }

        order.setAdminStockNote(note);
        order.setStockHandlingStatus("NEXT_DAY_STOCK_ADJUSTED");
        order.setDeliveryMode("EXTERNAL_PARTNER");
        order.setPlannedExternalProvider(chosenProvider);
        order.setCodAllowed(false); // Strictly NO Cash on Delivery for external partners!

        if (order.getBalanceDueAmount().compareTo(BigDecimal.ZERO) > 0) {
            order.setStatus("AWAITING_PARTNER_BALANCE_50");
            order.addHistory("PARTNER_BALANCE_REQUESTED", "Stock confirmed for Delivery Partner (" + chosenProvider
                    + "). Customer notified to pay Rs. " + wholeStr(order.getBalanceDueAmount())
                    + " via UPI (App/QR/UPI ID) or cancel for refund of Rs. " + wholeStr(order.getPaidAmount()) + ".");

            whatsAppService.sendToCustomer(order.getCustomerPhone(), "PAYMENT_QR", order.getOrderNumber(),
                    "Stock Available for Order " + order.getOrderNumber() + "! " + note
                            + "\n• Pay remaining Rs. " + wholeStr(order.getBalanceDueAmount())
                            + " (incl. delivery fee Rs. " + wholeStr(order.getDeliveryFee())
                            + ") via UPI App, QR Code, or UPI ID (" + settings.getUpiVpa() + ") to dispatch immediately."
                            + "\n• Or cancel before dispatch to receive a 100% refund of your Rs. " + wholeStr(order.getPaidAmount()) + " advance.");
            return orderRepo.save(order);
        }

        orderRepo.save(order);
        return dispatchViaExternalPartner(order, chosenProvider);
    }

    /**
     * PATH 2 (Admin Own Fleet — Assign Specific Fleet Driver):
     * Admin assigns order to a specific Driver -> dispatches immediately & gives customer WhatsApp options:
     *   Cash on Delivery (ONLY for Admin Fleet!), UPI App, UPI QR Code, or UPI ID.
     * Driver collects cash/UPI and updates payment status directly in their own Driver account!
     */
    @Transactional
    public CustomerOrder assignPrebookToOwnDriver(Long orderId, Long driverId, String adminNote) {
        CustomerOrder order = getOrder(orderId);
        BusinessSettings settings = settingsService.getSettings();

        AppUser driver = userRepo.findById(driverId)
                .orElseThrow(() -> new IllegalArgumentException("Selected driver not found."));
        if (driver.getRole() != UserRole.DELIVERY_DRIVER || !driver.isActive()) {
            throw new IllegalArgumentException("Selected user is not an active Fleet Driver.");
        }

        String note = (adminNote != null && !adminNote.isBlank())
                ? adminNote.trim()
                : "Fresh stock packed! Assigned to our own delivery driver " + driver.getFullName() + ".";

        order.setAdminStockNote(note);
        order.setStockHandlingStatus("DISPATCHED");
        order.setDeliveryMode("ADMIN_FLEET");
        order.setDeliveryProvider("INTERNAL_FLEET");
        order.setVehicleType("Admin Fleet • Driver: " + driver.getFullName());
        order.setDeliveryBookingRef("EF-DRV-" + order.getOrderNumber());
        order.setDeliveryEtaMinutes("Scheduled Route");
        order.setAssignedDriverId(driver.getId());
        order.setAssignedDriverName(driver.getFullName());
        order.setAssignedDriverPhone(driver.getPhone());
        order.setCodAllowed(true); // Cash on Delivery ENABLED strictly because Admin Own Fleet is delivering!
        order.setStatus("OUT_FOR_DELIVERY");

        inventoryService.consumeOnDispatch(order.getId(), order.getOrderNumber());
        order.addHistory("ASSIGNED_OWN_DRIVER", "Assigned to Admin Fleet Driver " + driver.getFullName()
                + " (" + driver.getPhone() + "). COD & UPI options enabled for remaining Rs. "
                + wholeStr(order.getBalanceDueAmount()) + ".");

        whatsAppService.sendToCustomer(order.getCustomerPhone(), "UTILITY_ORDER", order.getOrderNumber(),
                "Out for Delivery via ExoticFresh Fleet! Driver: " + driver.getFullName() + " (" + driver.getPhone() + ")."
                        + (order.getBalanceDueAmount().signum() > 0
                        ? "\nRemaining Balance: Rs. " + wholeStr(order.getBalanceDueAmount())
                        + "\nChoose how to pay:\n1) Cash on Delivery (pay driver)\n2) UPI App\n3) Scan UPI QR Code\n4) UPI ID: " + settings.getUpiVpa()
                        : "\nOrder is 100% paid."));

        whatsAppService.sendToCustomer(driver.getPhone(), "UTILITY_ADMIN_ALERT", order.getOrderNumber(),
                "New Delivery Assigned: Order " + order.getOrderNumber() + " for " + order.getCustomerName()
                        + " (" + order.getDeliveryAddress() + "). Collect Rs. " + wholeStr(order.getBalanceDueAmount())
                        + " (Cash or UPI) and update in your Driver Portal.");

        return orderRepo.save(order);
    }

    /**
     * Customer cancels Pre-Booking before dispatch & receives refund of initial 50% advance.
     */
    @Transactional
    public CustomerOrder cancelPrebookAndRefundAdvance(Long orderId, String reason) {
        CustomerOrder order = getOrder(orderId);
        if (!List.of("PENDING_NEXT_DAY_STOCK", "PENDING_PACKING_CONFIRMATION", "AWAITING_PARTNER_BALANCE_50", "ESCALATED_URGENT")
                .contains(order.getStatus())) {
            throw new IllegalStateException("Order " + order.getOrderNumber() + " cannot be cancelled once dispatched or completed.");
        }

        inventoryService.releaseReservationsForOrder(order.getId());
        BigDecimal refundAmt = order.getPaidAmount();
        if (refundAmt.compareTo(BigDecimal.ZERO) > 0) {
            paymentService.recordPaymentIdempotently(
                    order.getId(), order.getOrderNumber(),
                    "REFUND-ADV50-" + order.getOrderNumber(),
                    refundAmt, "REFUND", "UPI_REFUND", "REFUNDED", null, null
            );
            order.setRefundedAmount(refundAmt);
        }

        order.setBalanceDueAmount(BigDecimal.ZERO.setScale(2));
        order.setPaymentStatus("REFUNDED");
        order.setStatus("CANCELLED_REFUNDED");
        order.setStockHandlingStatus("RELEASED");
        String note = (reason != null && !reason.isBlank()) ? reason.trim() : "Customer cancelled before dispatch.";
        order.addHistory("CANCELLED_REFUNDED", note + " Refund of Rs. " + wholeStr(refundAmt) + " initiated to original UPI.");

        whatsAppService.sendToCustomer(order.getCustomerPhone(), "UTILITY_ORDER", order.getOrderNumber(),
                "Order " + order.getOrderNumber() + " cancelled as requested. Refund of Rs. " + wholeStr(refundAmt)
                        + " (your first 50% advance) has been initiated.");
        whatsAppService.sendToAdmin("UTILITY_ADMIN_ALERT", order.getOrderNumber(),
                "Customer cancelled Pre-Booking " + order.getOrderNumber() + ". Stock released; Rs. " + wholeStr(refundAmt) + " refund logged.");

        return orderRepo.save(order);
    }

    /**
     * Settles remaining 50% via UPI_APP, UPI_QR, UPI_ID, or CASH_ON_DELIVERY (Admin Fleet Driver ONLY!).
     * - If External Delivery Partner order: paying remaining 50% immediately hands over & dispatches to delivery partner!
     * - If Admin Own Fleet order: driver/customer confirms Cash or UPI -> records in Driver's payment history & completes delivery!
     */
    @Transactional
    public CustomerOrder settleBalance(Long orderId, String paymentMethod, AppUser actor) {
        CustomerOrder order = getOrder(orderId);
        if (order.getBalanceDueAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("Order " + order.getOrderNumber() + " is already 100% paid.");
        }

        String method = normalizePaymentMethod(paymentMethod);
        if ("CASH_ON_DELIVERY".equals(method)) {
            if (!order.isCodAllowed() || !"ADMIN_FLEET".equals(order.getDeliveryMode())) {
                throw new IllegalStateException("Cash on Delivery is only available for orders delivered by ExoticFresh's own fleet.");
            }
            if (actor == null || !actor.getRole().isStaff()) {
                throw new ForbiddenException("Only the assigned Fleet Driver or Admin can confirm Cash on Delivery receipt.");
            }
            if (actor.getRole() == UserRole.DELIVERY_DRIVER && !actor.getId().equals(order.getAssignedDriverId())) {
                throw new ForbiddenException("You can only record cash payments for deliveries assigned to you.");
            }
        }

        BigDecimal balance = order.getBalanceDueAmount();
        Long driverId = order.getAssignedDriverId();
        String driverName = order.getAssignedDriverName();
        if (actor != null && actor.getRole() == UserRole.DELIVERY_DRIVER) {
            driverId = actor.getId();
            driverName = actor.getFullName();
        }

        paymentService.recordPaymentIdempotently(
                order.getId(), order.getOrderNumber(),
                "PAY-BAL50-" + order.getOrderNumber(),
                balance, "BALANCE_50", method, "SUCCESS",
                driverId, driverName
        );

        order.setPaidAmount(order.getGrandTotal());
        order.setBalanceDueAmount(BigDecimal.ZERO.setScale(2));
        order.setPaymentStatus("SETTLED_100");
        order.setFinalPaymentMethod(method);

        // Path 1: External Delivery Partner order -> auto-handover immediately once paid!
        if ("AWAITING_PARTNER_BALANCE_50".equals(order.getStatus())) {
            order.addHistory("BALANCE_50_PAID", "Remaining Rs. " + wholeStr(balance) + " paid via " + method
                    + ". Handing over to delivery partner now.");
            orderRepo.save(order);
            String provider = order.getPlannedExternalProvider() != null ? order.getPlannedExternalProvider() : "AUTO_EXTERNAL";
            return dispatchViaExternalPartner(order, provider);
        }

        // Path 2: Admin Own Fleet order -> settled & delivered!
        if ("OUT_FOR_DELIVERY".equals(order.getStatus())) {
            order.setStatus("DELIVERED");
            order.addHistory("DELIVERED_PAID", "Remaining Rs. " + wholeStr(balance) + " collected via " + method
                    + (driverName != null ? " (Driver: " + driverName + ")" : "") + ". Order delivered.");
            whatsAppService.sendToCustomer(order.getCustomerPhone(), "PAYMENT_QR", order.getOrderNumber(),
                    "Thank you! Rs. " + wholeStr(balance) + " received via " + method + " for Order " + order.getOrderNumber()
                            + ". Order delivered.");
            return orderRepo.save(order);
        }

        // Early balance payment before admin dispatch choice
        order.setStatus("READY_FOR_DISPATCH");
        order.addHistory("BALANCE_50_PAID", "Remaining Rs. " + wholeStr(balance) + " paid via " + method + ". Order is 100% paid.");
        return orderRepo.save(order);
    }

    @Transactional
    public CustomerOrder sendBalancePaymentReminder(Long orderId) {
        CustomerOrder order = getOrder(orderId);
        BusinessSettings settings = settingsService.getSettings();
        if (order.getBalanceDueAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("Order " + order.getOrderNumber() + " is already 100% paid.");
        }
        order.addHistory("PAYMENT_REMINDER_SENT", "WhatsApp reminder sent for remaining Rs. " + wholeStr(order.getBalanceDueAmount()) + ".");
        whatsAppService.sendToCustomer(order.getCustomerPhone(), "PAYMENT_QR", order.getOrderNumber(),
                "Reminder for Order " + order.getOrderNumber() + ": Pay remaining Rs. " + wholeStr(order.getBalanceDueAmount())
                        + " via UPI App, QR Code, or UPI ID (" + settings.getUpiVpa() + ")"
                        + (order.isCodAllowed() ? " or Cash to your assigned driver." : " to dispatch immediately, or cancel for a refund."));
        return orderRepo.save(order);
    }

    /**
     * Generic dispatch helper (for already-100%-paid orders like READY_FOR_DISPATCH).
     */
    @Transactional
    public CustomerOrder assignDeliveryAndDispatch(Long orderId, String providerCode) {
        CustomerOrder order = getOrder(orderId);
        if (order.getBalanceDueAmount().compareTo(BigDecimal.ZERO) > 0 && !"INTERNAL_FLEET".equalsIgnoreCase(providerCode)) {
            throw new IllegalStateException("External partner dispatch requires remaining Rs. "
                    + wholeStr(order.getBalanceDueAmount()) + " to be paid first. Use 'Handover to Delivery Partner' to notify customer.");
        }
        if ("INTERNAL_FLEET".equalsIgnoreCase(providerCode)) {
            order.setDeliveryMode("ADMIN_FLEET");
            order.setDeliveryProvider("INTERNAL_FLEET");
            order.setVehicleType("Admin Own Team");
            order.setDeliveryBookingRef("EF-OWN-" + order.getOrderNumber());
            order.setCodAllowed(true);
            order.setStatus("OUT_FOR_DELIVERY");
            inventoryService.consumeOnDispatch(order.getId(), order.getOrderNumber());
            order.setStockHandlingStatus("DISPATCHED");
            order.addHistory("DISPATCHED", "Dispatched via ExoticFresh Own Team.");
            return orderRepo.save(order);
        }
        return dispatchViaExternalPartner(order, providerCode);
    }

    private CustomerOrder dispatchViaExternalPartner(CustomerOrder order, String providerCode) {
        DeliveryBookingResult booking;
        if ("AUTO_EXTERNAL".equalsIgnoreCase(providerCode)) {
            var outcome = deliveryOrchestrator.autoBookBestExternal(
                    order.getOrderNumber(), order.getDeliveryAddress(),
                    order.getDropLat(), order.getDropLng(),
                    order.getCustomerName(), order.getCustomerPhone(),
                    order.getTotalWeightKg());
            if (!outcome.booked()) {
                throw new IllegalStateException("External delivery booking failed: " + String.join(" | ", outcome.attemptLogs()));
            }
            booking = outcome.booking();
            order.setDeliveryMode("AUTO_EXTERNAL");
        } else {
            booking = deliveryOrchestrator.bookSpecificProvider(
                    providerCode, order.getOrderNumber(), order.getDeliveryAddress(),
                    order.getDropLat(), order.getDropLng(),
                    order.getCustomerName(), order.getCustomerPhone(),
                    order.getTotalWeightKg());
            if (!booking.success()) {
                throw new IllegalStateException("Delivery booking failed: " + booking.failureReason());
            }
            order.setDeliveryMode("EXTERNAL_PARTNER");
        }

        order.setDeliveryProvider(booking.providerCode());
        order.setVehicleType(booking.vehicleType());
        order.setDeliveryBookingRef(booking.bookingReference());
        order.setDeliveryTrackingUrl(booking.trackingUrl());
        order.setDeliveryEtaMinutes(booking.etaMinutes() + " mins");
        order.setStatus("OUT_FOR_DELIVERY");

        inventoryService.consumeOnDispatch(order.getId(), order.getOrderNumber());
        order.setStockHandlingStatus("DISPATCHED");
        order.addHistory("DISPATCHED_PARTNER", "Handed over to " + booking.providerName() + " (" + booking.vehicleType()
                + ", Ref: " + booking.bookingReference() + ").");

        whatsAppService.sendToCustomer(order.getCustomerPhone(), "UTILITY_ORDER", order.getOrderNumber(),
                "Order " + order.getOrderNumber() + " is out for delivery via " + booking.providerName()
                        + " (" + booking.vehicleType() + ", ETA ~" + booking.etaMinutes() + " mins).");
        return orderRepo.save(order);
    }

    @Transactional
    public CustomerOrder markDelivered(Long orderId) {
        CustomerOrder order = getOrder(orderId);
        if (order.getBalanceDueAmount().compareTo(BigDecimal.ZERO) > 0) {
            throw new IllegalStateException("Remaining balance of Rs. " + wholeStr(order.getBalanceDueAmount())
                    + " must be collected (Cash or UPI) before completing delivery.");
        }
        order.setStatus("DELIVERED");
        order.addHistory("DELIVERED", "Order delivered successfully.");
        whatsAppService.sendToCustomer(order.getCustomerPhone(), "UTILITY_ORDER", order.getOrderNumber(),
                "Delivered! Your ExoticFresh Order " + order.getOrderNumber() + " has been delivered.");
        return orderRepo.save(order);
    }

    @Transactional
    public CustomerOrder escalateUnreviewedOrder(Long orderId) {
        CustomerOrder order = getOrder(orderId);
        if (!List.of("PENDING_NEXT_DAY_STOCK", "PENDING_PACKING_CONFIRMATION", "READY_FOR_DISPATCH", "ESCALATED_URGENT")
                .contains(order.getStatus())) {
            throw new IllegalStateException("Order " + order.getOrderNumber() + " does not need escalation.");
        }
        if (order.getEscalationLevel() == 0) {
            order.setEscalationLevel(1);
            order.addHistory("REMINDER_SENT", "WhatsApp reminder sent to Admin.");
            whatsAppService.sendToAdmin("ESCALATION_ALERT", order.getOrderNumber(),
                    "Reminder: Order " + order.getOrderNumber() + " (" + order.getTotalWeightKg() + " kg) awaits action.");
            return orderRepo.save(order);
        }
        order.setEscalationLevel(2);
        order.setStatus("ESCALATED_URGENT");
        order.addHistory("ESCALATED_TO_OWNER", "Escalated to Owner via WhatsApp.");
        whatsAppService.sendToOwnerBackup("ESCALATION_ALERT", order.getOrderNumber(),
                "URGENT: Order " + order.getOrderNumber() + " (Rs. " + wholeStr(order.getGrandTotal())
                        + ", " + order.getTotalWeightKg() + " kg) needs immediate attention.");
        return orderRepo.save(order);
    }

    private BigDecimal lowestExternalDeliveryFee(double dropLat, double dropLng, BigDecimal weightKg) {
        List<DeliveryQuote> quotes = deliveryOrchestrator.estimateAllQuotes(dropLat, dropLng, weightKg, false);
        BigDecimal min = quotes.stream()
                .filter(DeliveryQuote::serviceable)
                .map(DeliveryQuote::estimatedFeeInr)
                .min(BigDecimal::compareTo)
                .orElse(BigDecimal.ZERO);
        return roundWholeRupee(min);
    }

    private BigDecimal specificProviderFee(String code, double dropLat, double dropLng, BigDecimal weightKg) {
        return deliveryOrchestrator.estimateAllQuotes(dropLat, dropLng, weightKg, false).stream()
                .filter(q -> q.providerCode().equalsIgnoreCase(code) && q.serviceable())
                .map(DeliveryQuote::estimatedFeeInr)
                .findFirst()
                .map(OrderService::roundWholeRupee)
                .orElseGet(() -> lowestExternalDeliveryFee(dropLat, dropLng, weightKg));
    }

    private String normalizePaymentMethod(String method) {
        if (method == null || method.isBlank()) return "UPI_QR";
        return switch (method.trim().toUpperCase()) {
            case "CASH", "COD", "CASH_ON_DELIVERY" -> "CASH_ON_DELIVERY";
            case "UPI_APP" -> "UPI_APP";
            case "UPI_ID" -> "UPI_ID";
            default -> "UPI_QR";
        };
    }

    public static BigDecimal roundWholeRupee(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).setScale(2);
    }

    private static String wholeStr(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    public CustomerOrder getOrder(Long id) {
        return orderRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Order not found."));
    }

    public List<CustomerOrder> listAllOrders() {
        return orderRepo.findAllByOrderByCreatedAtDesc();
    }

    public List<CustomerOrder> listOrdersForCustomer(Long customerId) {
        return orderRepo.findByCustomerIdOrderByCreatedAtDesc(customerId);
    }

    public List<CustomerOrder> listOrdersForDriver(Long driverId) {
        return orderRepo.findByAssignedDriverIdOrderByCreatedAtDesc(driverId);
    }
}
