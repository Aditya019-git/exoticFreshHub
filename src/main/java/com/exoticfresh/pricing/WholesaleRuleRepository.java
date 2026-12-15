package com.exoticfresh.pricing;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WholesaleRuleRepository extends JpaRepository<WholesaleRule, Long> {
    List<WholesaleRule> findByActiveTrueAndThresholdTypeOrderByMinThresholdAsc(String thresholdType);
    List<WholesaleRule> findAllByOrderByMinThresholdAsc();
}
