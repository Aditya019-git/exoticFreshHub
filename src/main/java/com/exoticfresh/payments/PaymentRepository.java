package com.exoticfresh.payments;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<PaymentRecord, Long> {
    Optional<PaymentRecord> findByIdempotencyKey(String idempotencyKey);
    List<PaymentRecord> findByOrderIdOrderByCreatedAtAsc(Long orderId);
    List<PaymentRecord> findByCollectedByDriverIdOrderByCreatedAtDesc(Long driverId);
    List<PaymentRecord> findAllByOrderByCreatedAtDesc();
}
