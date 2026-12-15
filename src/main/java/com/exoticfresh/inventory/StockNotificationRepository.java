package com.exoticfresh.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface StockNotificationRepository extends JpaRepository<StockNotificationSubscription, Long> {
    Optional<StockNotificationSubscription> findByProductIdAndUserIdAndNotifiedFalse(Long productId, Long userId);
    List<StockNotificationSubscription> findByUserIdAndNotifiedFalse(Long userId);
    List<StockNotificationSubscription> findByProductIdAndNotifiedFalse(Long productId);
}
