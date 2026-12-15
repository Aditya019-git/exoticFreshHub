package com.exoticfresh.identity;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByPhone(String phone);
    List<AppUser> findByRoleOrderByCreatedAtDesc(UserRole role);
    List<AppUser> findByRoleNotOrderByCreatedAtAsc(UserRole excludedRole);
}
