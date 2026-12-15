package com.exoticfresh;

import com.exoticfresh.catalogue.ProductRepository;
import com.exoticfresh.identity.*;
import com.exoticfresh.inventory.InventoryBalance;
import com.exoticfresh.inventory.InventoryService;
import com.exoticfresh.orders.CustomerOrder;
import com.exoticfresh.orders.OrderService;
import com.exoticfresh.payments.InvoicePdfService;
import com.exoticfresh.payments.PaymentRecord;
import com.exoticfresh.payments.PaymentService;
import com.exoticfresh.payments.QrCodeService;
import com.exoticfresh.pricing.PricingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ExoticFreshWorkflowTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @Autowired private UserRepository userRepo;
    @Autowired private StaffManagementService staffService;
    @Autowired private AddressService addressService;
    @Autowired private ProductRepository productRepo;
    @Autowired private InventoryService inventoryService;
    @Autowired private OrderService orderService;
    @Autowired private PaymentService paymentService;
    @Autowired private QrCodeService qrCodeService;
    @Autowired private InvoicePdfService invoicePdfService;

    @Test
    void verifyPackCombinationsRoundingPartnerCancelRefundAndDriverCodHistory() {
        AppUser buyer = userRepo.findByPhone("+919822999888").orElseGet(() -> {
            AppUser u = new AppUser();
            u.setPhone("+919822999888");
            u.setFullName("Aarav Deshmukh");
            u.setRole(UserRole.CUSTOMER);
            u.setActive(true);
            u.setProfileCompleted(true);
            return userRepo.save(u);
        });
        var savedAddr = addressService.addAddress(buyer.getId(), new AddressService.AddressRequest(
                "Kitchen", "Lane 4, High Street, Baner", "Near Balewadi Phata", "Baner",
                "411045", null, 18.5590, 73.7868, true
        ));

        // Create a Fleet Driver via Super Admin team service
        var driverView = staffService.createStaffMember(new StaffManagementService.CreateStaffRequest(
                "Suresh Driver", "9822666555", null, UserRole.DELIVERY_DRIVER));
        AppUser driver = userRepo.findById(driverView.id()).orElseThrow();

        Long broccoliId = productRepo.findAll().stream()
                .filter(p -> p.getName().contains("Broccoli")).findFirst().orElseThrow().getId();
        Long zucchiniId = productRepo.findAll().stream()
                .filter(p -> p.getName().contains("Zucchini")).findFirst().orElseThrow().getId();
        Long avocadoId = productRepo.findAll().stream()
                .filter(p -> p.getName().contains("Avocado")).findFirst().orElseThrow().getId();

        BigDecimal initialBroccoli = inventoryService.getBalance(broccoliId).getAvailableUnits();

        // 1. Instant Order with pack combination: 1 kg (×1) + 250 g (×1) -> merges into ONE single item (1.25 kg, ₹175)!
        CustomerOrder instant = orderService.placeOrder(buyer, new OrderService.PlaceOrderRequest(
                savedAddr.getId(), "INSTANT",
                List.of(
                        new PricingService.CartLineInput(broccoliId, new BigDecimal("1"), "1 kg", 1),
                        new PricingService.CartLineInput(broccoliId, new BigDecimal("0.25"), "250 g", 1)
                )
        ));
        assertEquals("PAID_FULL_100", instant.getPaymentStatus());
        assertEquals("OUT_FOR_DELIVERY", instant.getStatus());
        assertEquals(1, instant.getItems().size(), "Same product combinations must merge into 1 single item");
        assertEquals("1.25 kg", instant.getItems().get(0).getPackagingSnapshot());
        assertEquals(0, instant.getSubtotal().compareTo(new BigDecimal("175.00")));
        InventoryBalance afterInstant = inventoryService.getBalance(broccoliId);
        assertEquals(0, afterInstant.getAvailableUnits().compareTo(initialBroccoli.subtract(new BigDecimal("1.250"))));

        // 2. Whole-rupee rounding on 50% pre-booking (Broccoli 250g = ₹35 -> ₹18 advance + ₹17 remaining, NO .50!)
        CustomerOrder oddOrder = orderService.placeOrder(buyer, new OrderService.PlaceOrderRequest(
                savedAddr.getId(), "WHOLESALE_NEXT_DAY",
                List.of(new PricingService.CartLineInput(broccoliId, new BigDecimal("0.25"), "250 g", 1))
        ));
        assertEquals(0, oddOrder.getPaidAmount().compareTo(new BigDecimal("18.00")));
        assertEquals(0, oddOrder.getBalanceDueAmount().compareTo(new BigDecimal("17.00")));

        // 3. Path 1 (External Delivery Partner Handover): adds partner delivery fee, blocks COD, supports Cancel & Refund!
        CustomerOrder partnerWait = orderService.confirmPrebookForDeliveryPartner(oddOrder.getId(), "AUTO_EXTERNAL", "Stock ready");
        assertEquals("AWAITING_PARTNER_BALANCE_50", partnerWait.getStatus());
        assertFalse(partnerWait.isCodAllowed());
        assertTrue(partnerWait.getDeliveryFee().signum() > 0, "Partner delivery fee must be charged for 250g order");

        // COD must be rejected on external partner orders
        assertThrows(IllegalStateException.class,
                () -> orderService.settleBalance(partnerWait.getId(), "CASH_ON_DELIVERY", driver));

        // Customer cancels before dispatch -> full refund of initial ₹18 advance + stock released!
        CustomerOrder cancelled = orderService.cancelPrebookAndRefundAdvance(partnerWait.getId(), "Changed mind");
        assertEquals("CANCELLED_REFUNDED", cancelled.getStatus());
        assertEquals(0, cancelled.getRefundedAmount().compareTo(new BigDecimal("18.00")));

        // 4. Path 1b: Partner handover -> 500 g + 2x250 g Zucchini merges to ONE 1 kg item (exact ₹110, NOT ₹111!)
        CustomerOrder partnerPaidOrder = orderService.placeOrder(buyer, new OrderService.PlaceOrderRequest(
                savedAddr.getId(), "WHOLESALE_NEXT_DAY",
                List.of(
                        new PricingService.CartLineInput(zucchiniId, new BigDecimal("0.5"), "500 g", 1),
                        new PricingService.CartLineInput(zucchiniId, new BigDecimal("0.25"), "250 g", 2)
                )
        ));
        assertEquals(1, partnerPaidOrder.getItems().size());
        assertEquals("1 kg", partnerPaidOrder.getItems().get(0).getPackagingSnapshot());
        assertEquals(0, partnerPaidOrder.getSubtotal().compareTo(new BigDecimal("110.00")));
        orderService.confirmPrebookForDeliveryPartner(partnerPaidOrder.getId(), "AUTO_EXTERNAL", "Ready");
        CustomerOrder autoHandedOver = orderService.settleBalance(partnerPaidOrder.getId(), "UPI_APP", buyer);
        assertEquals("SETTLED_100", autoHandedOver.getPaymentStatus());
        assertEquals("OUT_FOR_DELIVERY", autoHandedOver.getStatus());
        assertEquals("UPI_APP", autoHandedOver.getFinalPaymentMethod());

        // 5. Path 2 (Admin Own Fleet Specific Driver): 5 kg × 6 = 30 kg wholesale + Avocados -> COD allowed -> Driver marks Cash!
        inventoryService.subscribeBackInStock(avocadoId, buyer);
        CustomerOrder bulkFleet = orderService.placeOrder(buyer, new OrderService.PlaceOrderRequest(
                savedAddr.getId(), "WHOLESALE_NEXT_DAY",
                List.of(
                        new PricingService.CartLineInput(broccoliId, new BigDecimal("5"), "5 kg", 3), // 15 kg
                        new PricingService.CartLineInput(zucchiniId, new BigDecimal("5"), "5 kg", 3), // 15 kg -> 30 kg wholesale!
                        new PricingService.CartLineInput(avocadoId, new BigDecimal("1"), "1 piece", 4)
                )
        ));
        assertTrue(bulkFleet.getDiscountAmount().signum() > 0, "Combined 30 kg wholesale discount must apply");
        assertTrue(qrCodeService.generateQrPngBytes(bulkFleet.getBalanceQrUpiUri(), 200).length > 200);
        assertTrue(invoicePdfService.generateBillOfSupplyPdf(bulkFleet).length > 500);

        CustomerOrder assignedToDriver = orderService.assignPrebookToOwnDriver(bulkFleet.getId(), driver.getId(), "Loaded in tempo");
        assertEquals("OUT_FOR_DELIVERY", assignedToDriver.getStatus());
        assertTrue(assignedToDriver.isCodAllowed());
        assertEquals(driver.getId(), assignedToDriver.getAssignedDriverId());

        // Driver collects Cash on Delivery -> updates payment & logs in Driver's payment history!
        BigDecimal cashAmount = assignedToDriver.getBalanceDueAmount();
        CustomerOrder cashSettled = orderService.settleBalance(bulkFleet.getId(), "CASH_ON_DELIVERY", driver);
        assertEquals("DELIVERED", cashSettled.getStatus());
        assertEquals("CASH_ON_DELIVERY", cashSettled.getFinalPaymentMethod());
        assertEquals(0, cashSettled.getBalanceDueAmount().compareTo(BigDecimal.ZERO));

        List<PaymentRecord> driverHistory = paymentService.listPaymentsByDriver(driver.getId());
        assertEquals(1, driverHistory.size());
        assertEquals("CASH_ON_DELIVERY", driverHistory.get(0).getPaymentMode());
        assertEquals(0, driverHistory.get(0).getAmount().compareTo(cashAmount));

        // 6. Farmer restock receipt triggers automatic WhatsApp back-in-stock alert!
        inventoryService.recordFarmerReceipt(avocadoId, new BigDecimal("12"), "Fresh Avocados");
        assertFalse(inventoryService.listMyPendingAlertProductIds(buyer.getId()).contains(avocadoId));
    }
}
