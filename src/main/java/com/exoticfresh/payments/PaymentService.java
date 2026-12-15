package com.exoticfresh.payments;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepo;

    public PaymentService(PaymentRepository paymentRepo) {
        this.paymentRepo = paymentRepo;
    }

    @Transactional
    public PaymentRecord recordPaymentIdempotently(Long orderId, String orderNumber,
                                                   String idempotencyKey, BigDecimal amount,
                                                   String phase, String mode) {
        return recordPaymentIdempotently(orderId, orderNumber, idempotencyKey, amount, phase, mode, "SUCCESS", null, null);
    }

    @Transactional
    public PaymentRecord recordPaymentIdempotently(Long orderId, String orderNumber,
                                                   String idempotencyKey, BigDecimal amount,
                                                   String phase, String mode, String status,
                                                   Long driverId, String driverName) {
        return paymentRepo.findByIdempotencyKey(idempotencyKey).orElseGet(() -> {
            PaymentRecord rec = new PaymentRecord();
            rec.setOrderId(orderId);
            rec.setOrderNumber(orderNumber);
            rec.setIdempotencyKey(idempotencyKey);
            rec.setAmount(amount);
            rec.setPaymentPhase(phase);
            rec.setPaymentMode(mode);
            rec.setStatus(status);
            rec.setCollectedByDriverId(driverId);
            rec.setCollectedByDriverName(driverName);
            String prefix = "CASH_ON_DELIVERY".equals(mode) ? "CASH-" : ("REFUND".equals(phase) ? "RFD-" : "UPI-");
            rec.setGatewayReference(prefix + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            return paymentRepo.save(rec);
        });
    }

    public List<PaymentRecord> listPaymentsForOrder(Long orderId) {
        return paymentRepo.findByOrderIdOrderByCreatedAtAsc(orderId);
    }

    public List<PaymentRecord> listPaymentsByDriver(Long driverId) {
        return paymentRepo.findByCollectedByDriverIdOrderByCreatedAtDesc(driverId);
    }

    public List<PaymentRecord> listAllPayments() {
        return paymentRepo.findAllByOrderByCreatedAtDesc();
    }
}
