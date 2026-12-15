package com.exoticfresh.identity;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Super Admin staff role management (creates Admin Staff, Warehouse Staff, Delivery Manager — excludes Customer).
 */
@Service
public class StaffManagementService {

    public record CreateStaffRequest(String fullName, String phone, String email, UserRole role) {}
    public record UpdateStaffRequest(String fullName, String email, UserRole role, Boolean active) {}

    public record StaffView(
            Long id,
            String fullName,
            String phone,
            String email,
            UserRole role,
            String roleLabel,
            boolean active,
            Instant createdAt
    ) {}

    public record CustomerDirectoryView(
            Long id,
            String fullName,
            String phone,
            String email,
            boolean profileCompleted,
            int savedAddressCount,
            String defaultArea,
            String defaultPincode,
            boolean hasExactLocation,
            Instant createdAt
    ) {}

    private final UserRepository userRepo;
    private final CustomerAddressRepository addressRepo;

    public StaffManagementService(UserRepository userRepo, CustomerAddressRepository addressRepo) {
        this.userRepo = userRepo;
        this.addressRepo = addressRepo;
    }

    public List<StaffView> listAllStaff() {
        return userRepo.findByRoleNotOrderByCreatedAtAsc(UserRole.CUSTOMER)
                .stream()
                .map(this::toStaffView)
                .toList();
    }

    public List<StaffView> listActiveDrivers() {
        return userRepo.findByRoleOrderByCreatedAtDesc(UserRole.DELIVERY_DRIVER)
                .stream()
                .filter(AppUser::isActive)
                .map(this::toStaffView)
                .toList();
    }

    @Transactional
    public StaffView createStaffMember(CreateStaffRequest req) {
        if (req.fullName() == null || req.fullName().trim().length() < 2) {
            throw new IllegalArgumentException("Please enter the team member's full name.");
        }
        if (req.role() == null || !req.role().canBeCreatedByAdmin()) {
            throw new IllegalArgumentException("Admin can only create internal roles: Admin Staff, Warehouse Staff, or Delivery Manager.");
        }
        String phone = AuthService.normalizeIndianPhone(req.phone());
        if (userRepo.findByPhone(phone).isPresent()) {
            throw new IllegalStateException("This mobile number is already registered in ExoticFresh.");
        }

        AppUser staff = new AppUser();
        staff.setFullName(req.fullName().trim());
        staff.setPhone(phone);
        staff.setEmail(AuthService.cleanOptionalEmail(req.email()));
        staff.setRole(req.role());
        staff.setActive(true);
        staff.setProfileCompleted(true);
        return toStaffView(userRepo.save(staff));
    }

    @Transactional
    public StaffView updateStaffMember(Long staffId, UpdateStaffRequest req) {
        AppUser staff = userRepo.findById(staffId)
                .orElseThrow(() -> new IllegalArgumentException("Team member not found."));
        if (staff.getRole() == UserRole.SUPER_ADMIN) {
            throw new IllegalStateException("Super Admin role and active status cannot be modified.");
        }
        if (staff.getRole() == UserRole.CUSTOMER) {
            throw new IllegalStateException("Cannot edit customer accounts from Team Management.");
        }
        if (req.fullName() != null && !req.fullName().isBlank()) {
            staff.setFullName(req.fullName().trim());
        }
        if (req.email() != null) {
            staff.setEmail(AuthService.cleanOptionalEmail(req.email()));
        }
        if (req.role() != null) {
            if (!req.role().canBeCreatedByAdmin()) {
                throw new IllegalArgumentException("Invalid staff role selected.");
            }
            staff.setRole(req.role());
        }
        if (req.active() != null) {
            staff.setActive(req.active());
        }
        staff.setUpdatedAt(Instant.now());
        return toStaffView(userRepo.save(staff));
    }

    public List<CustomerDirectoryView> listCustomers() {
        return userRepo.findByRoleOrderByCreatedAtDesc(UserRole.CUSTOMER)
                .stream()
                .map(c -> {
                    List<CustomerAddress> addrs = addressRepo.findByUserIdOrderByDefaultAddressDescCreatedAtDesc(c.getId());
                    CustomerAddress def = addrs.isEmpty() ? null : addrs.get(0);
                    return new CustomerDirectoryView(
                            c.getId(),
                            c.getFullName() != null ? c.getFullName() : "Onboarding Pending",
                            c.getPhone(),
                            c.getEmail(),
                            c.isProfileCompleted(),
                            addrs.size(),
                            def != null ? def.getArea() : "-",
                            def != null ? def.getPincode() : "-",
                            def != null && ((def.getLatitude() != null && def.getLongitude() != null) || def.getGoogleMapsLink() != null),
                            c.getCreatedAt()
                    );
                }).toList();
    }

    private StaffView toStaffView(AppUser u) {
        return new StaffView(
                u.getId(), u.getFullName(), u.getPhone(), u.getEmail(),
                u.getRole(), u.getRole().displayLabel(), u.isActive(), u.getCreatedAt()
        );
    }
}
