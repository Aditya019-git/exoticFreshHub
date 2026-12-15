package com.exoticfresh.identity;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, Long> {
    List<CustomerAddress> findByUserIdOrderByDefaultAddressDescCreatedAtDesc(Long userId);
    Optional<CustomerAddress> findByIdAndUserId(Long id, Long userId);
    Optional<CustomerAddress> findFirstByUserIdOrderByDefaultAddressDescCreatedAtDesc(Long userId);
    long countByUserId(Long userId);
}
