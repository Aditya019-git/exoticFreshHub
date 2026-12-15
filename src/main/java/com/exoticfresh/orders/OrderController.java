package com.exoticfresh.orders;

import com.exoticfresh.identity.AppUser;
import com.exoticfresh.identity.ForbiddenException;
import com.exoticfresh.identity.SessionGuard;
import com.exoticfresh.identity.UserRole;
import com.exoticfresh.payments.InvoicePdfService;
import com.exoticfresh.payments.PaymentRecord;
import com.exoticfresh.payments.PaymentService;
import com.exoticfresh.payments.QrCodeService;
import com.exoticfresh.settings.BusinessSettingsService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    public record HandoverPartnerReq(String providerCode, String adminNote) {}
    public record AssignDriverReq(Long driverId, String adminNote) {}
    public record CancelRefundReq(String reason) {}
    public record SettleBalanceReq(String paymentMethod) {}
    public record AssignDeliveryReq(String providerCode) {}

    private final OrderService orderService;
    private final QrCodeService qrCodeService;
    private final InvoicePdfService invoicePdfService;
    private final PaymentService paymentService;
    private final BusinessSettingsService settingsService;
    private final SessionGuard sessionGuard;

    public OrderController(OrderService orderService,
                           QrCodeService qrCodeService,
                           InvoicePdfService invoicePdfService,
                           PaymentService paymentService,
                           BusinessSettingsService settingsService,
                           SessionGuard sessionGuard) {
        this.orderService = orderService;
        this.qrCodeService = qrCodeService;
        this.invoicePdfService = invoicePdfService;
        this.paymentService = paymentService;
        this.settingsService = settingsService;
        this.sessionGuard = sessionGuard;
    }

    @PostMapping
    public CustomerOrder placeOrder(@RequestBody OrderService.PlaceOrderRequest req, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return orderService.placeOrder(user, req);
    }

    @GetMapping
    public List<CustomerOrder> listOrders(HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        if (user.getRole() == UserRole.DELIVERY_DRIVER) {
            return orderService.listOrdersForDriver(user.getId());
        }
        if (user.getRole().isStaff()) {
            return orderService.listAllOrders();
        }
        return orderService.listOrdersForCustomer(user.getId());
    }

    @GetMapping("/{id}")
    public CustomerOrder getOne(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        CustomerOrder order = orderService.getOrder(id);
        ensureCanAccessOrder(user, order);
        return order;
    }

    /** Path 1: Admin confirms stock & chooses External Delivery Partner -> customer pays remaining 50% (UPI) or cancels for refund */
    @PostMapping("/{id}/handover-partner")
    public CustomerOrder handoverToPartner(@PathVariable Long id,
                                           @RequestBody(required = false) HandoverPartnerReq req,
                                           HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        String provider = req != null ? req.providerCode() : "AUTO_EXTERNAL";
        String note = req != null ? req.adminNote() : null;
        return orderService.confirmPrebookForDeliveryPartner(id, provider, note);
    }

    /** Path 2: Admin confirms stock & assigns specific Own Fleet Driver -> enables Cash on Delivery + UPI App/QR/UPI ID */
    @PostMapping("/{id}/assign-driver")
    public CustomerOrder assignToOwnDriver(@PathVariable Long id,
                                           @RequestBody AssignDriverReq req,
                                           HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return orderService.assignPrebookToOwnDriver(id, req.driverId(), req.adminNote());
    }

    /** Customer or Admin cancels before dispatch & refunds first 50% advance */
    @PostMapping("/{id}/cancel-refund")
    public CustomerOrder cancelAndRefund(@PathVariable Long id,
                                         @RequestBody(required = false) CancelRefundReq req,
                                         HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        CustomerOrder order = orderService.getOrder(id);
        ensureCanAccessOrder(user, order);
        return orderService.cancelPrebookAndRefundAdvance(id, req != null ? req.reason() : null);
    }

    /** Settle remaining 50% via UPI_APP, UPI_QR, UPI_ID, or CASH_ON_DELIVERY (Admin Fleet Driver only) */
    @PostMapping("/{id}/settle-balance")
    public CustomerOrder settleBalance(@PathVariable Long id,
                                       @RequestBody(required = false) SettleBalanceReq req,
                                       HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        CustomerOrder order = orderService.getOrder(id);
        ensureCanAccessOrder(user, order);
        String method = req != null && req.paymentMethod() != null ? req.paymentMethod() : "UPI_QR";
        return orderService.settleBalance(id, method, user);
    }

    @PostMapping("/{id}/remind-balance")
    public CustomerOrder remindBalance(@PathVariable Long id, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return orderService.sendBalancePaymentReminder(id);
    }

    @PostMapping("/{id}/assign-delivery")
    public CustomerOrder assignDelivery(@PathVariable Long id,
                                        @RequestBody AssignDeliveryReq req,
                                        HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return orderService.assignDeliveryAndDispatch(id, req.providerCode());
    }

    @PostMapping("/{id}/escalate")
    public CustomerOrder escalate(@PathVariable Long id, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return orderService.escalateUnreviewedOrder(id);
    }

    @PostMapping("/{id}/mark-delivered")
    public CustomerOrder markDelivered(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireStaff(request);
        CustomerOrder order = orderService.getOrder(id);
        if (user.getRole() == UserRole.DELIVERY_DRIVER && !user.getId().equals(order.getAssignedDriverId())) {
            throw new ForbiddenException("You can only complete deliveries assigned to you.");
        }
        return orderService.markDelivered(id);
    }

    /** Driver's own Cash & UPI Collection Ledger + Delivery History */
    @GetMapping("/driver/history")
    public Map<String, Object> driverPaymentHistory(@RequestParam(required = false) Long driverId,
                                                    HttpServletRequest request) {
        AppUser user = sessionGuard.requireStaff(request);
        Long targetDriverId = user.getRole() == UserRole.DELIVERY_DRIVER
                ? user.getId()
                : (driverId != null ? driverId : user.getId());

        List<PaymentRecord> records = paymentService.listPaymentsByDriver(targetDriverId);
        List<CustomerOrder> assignedOrders = orderService.listOrdersForDriver(targetDriverId);

        BigDecimal totalCash = records.stream()
                .filter(p -> "CASH_ON_DELIVERY".equals(p.getPaymentMode()))
                .map(PaymentRecord::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalUpi = records.stream()
                .filter(p -> !"CASH_ON_DELIVERY".equals(p.getPaymentMode()) && !"REFUND".equals(p.getPaymentPhase()))
                .map(PaymentRecord::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long completedCount = assignedOrders.stream().filter(o -> "DELIVERED".equals(o.getStatus())).count();
        long activeCount = assignedOrders.stream().filter(o -> "OUT_FOR_DELIVERY".equals(o.getStatus())).count();

        return Map.of(
                "driverId", targetDriverId,
                "activeDeliveries", activeCount,
                "completedDeliveries", completedCount,
                "totalCashCollected", totalCash,
                "totalUpiCollected", totalUpi,
                "payments", records,
                "orders", assignedOrders
        );
    }

    @GetMapping("/{id}/balance-qr")
    public Map<String, Object> getBalanceQr(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        CustomerOrder order = orderService.getOrder(id);
        ensureCanAccessOrder(user, order);

        String upiVpa = settingsService.getSettings().getUpiVpa();
        if (order.getBalanceQrUpiUri() == null || order.getBalanceDueAmount().signum() <= 0) {
            return Map.of("orderNumber", order.getOrderNumber(), "balanceDue", BigDecimal.ZERO, "settled", true);
        }
        String dataUri = qrCodeService.generateQrDataUri(order.getBalanceQrUpiUri(), 260);
        return Map.of(
                "orderNumber", order.getOrderNumber(),
                "customerName", order.getCustomerName(),
                "balanceDue", order.getBalanceDueAmount(),
                "upiVpa", upiVpa,
                "upiUri", order.getBalanceQrUpiUri(),
                "qrDataUri", dataUri,
                "codAllowed", order.isCodAllowed(),
                "assignedDriverName", order.getAssignedDriverName() != null ? order.getAssignedDriverName() : "",
                "settled", false
        );
    }

    @GetMapping("/{id}/payments")
    public List<PaymentRecord> listOrderPayments(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        ensureCanAccessOrder(user, orderService.getOrder(id));
        return paymentService.listPaymentsForOrder(id);
    }

    @GetMapping(value = "/{id}/invoice.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadBillOfSupply(@PathVariable Long id, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        CustomerOrder order = orderService.getOrder(id);
        ensureCanAccessOrder(user, order);

        byte[] pdf = invoicePdfService.generateBillOfSupplyPdf(order);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"ExoticFresh-" + order.getOrderNumber() + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/reports/summary")
    public Map<String, Object> summaryReport(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        List<CustomerOrder> orders = orderService.listAllOrders();
        BigDecimal totalGross = orders.stream()
                .filter(o -> !"CANCELLED_REFUNDED".equals(o.getStatus()))
                .map(CustomerOrder::getGrandTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalPaid = orders.stream()
                .filter(o -> !"CANCELLED_REFUNDED".equals(o.getStatus()))
                .map(CustomerOrder::getPaidAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalBalance = orders.stream()
                .filter(o -> !"CANCELLED_REFUNDED".equals(o.getStatus()))
                .map(CustomerOrder::getBalanceDueAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalDiscount = orders.stream().map(CustomerOrder::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalDelivery = orders.stream().map(CustomerOrder::getDeliveryFee).reduce(BigDecimal.ZERO, BigDecimal::add);
        long instantCount = orders.stream().filter(o -> "INSTANT".equals(o.getOrderType())).count();
        long wholesaleCount = orders.stream().filter(o -> "WHOLESALE_NEXT_DAY".equals(o.getOrderType())).count();
        long pendingReview = orders.stream().filter(o ->
                List.of("PENDING_NEXT_DAY_STOCK", "PENDING_PACKING_CONFIRMATION", "AWAITING_PARTNER_BALANCE_50", "READY_FOR_DISPATCH", "ESCALATED_URGENT")
                        .contains(o.getStatus())).count();

        return Map.of(
                "totalOrders", orders.size(),
                "instantOrders", instantCount,
                "wholesaleOrders", wholesaleCount,
                "pendingAdminAction", pendingReview,
                "totalGrossRevenue", totalGross,
                "totalCollected", totalPaid,
                "outstandingBalance50Pct", totalBalance,
                "totalWholesaleDiscounts", totalDiscount,
                "totalDeliverySpend", totalDelivery
        );
    }

    private void ensureCanAccessOrder(AppUser user, CustomerOrder order) {
        if (user.getRole() == UserRole.DELIVERY_DRIVER) {
            if (!user.getId().equals(order.getAssignedDriverId())) {
                throw new ForbiddenException("This delivery is assigned to another driver.");
            }
            return;
        }
        if (!user.getRole().isStaff() && !order.getCustomerId().equals(user.getId())) {
            throw new ForbiddenException("You do not have permission to view this order.");
        }
    }
}
