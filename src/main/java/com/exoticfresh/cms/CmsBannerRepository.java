package com.exoticfresh.cms;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CmsBannerRepository extends JpaRepository<CmsBanner, Long> {
    List<CmsBanner> findByActiveTrueOrderByDisplayOrderAsc();
    List<CmsBanner> findAllByOrderByDisplayOrderAsc();
}
