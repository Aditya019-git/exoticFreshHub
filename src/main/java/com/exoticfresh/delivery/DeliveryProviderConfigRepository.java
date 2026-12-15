package com.exoticfresh.delivery;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DeliveryProviderConfigRepository extends JpaRepository<DeliveryProviderConfig, Long> {
    List<DeliveryProviderConfig> findAllByOrderByPriorityOrderAsc();
    Optional<DeliveryProviderConfig> findByProviderCode(String providerCode);
}
