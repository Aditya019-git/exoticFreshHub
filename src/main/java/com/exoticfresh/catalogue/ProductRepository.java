package com.exoticfresh.catalogue;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ProductRepository extends JpaRepository<Product, Long> {
    List<Product> findByActiveTrueAndHiddenFalseOrderByIdAsc();
    List<Product> findAllByOrderByIdAsc();
}
