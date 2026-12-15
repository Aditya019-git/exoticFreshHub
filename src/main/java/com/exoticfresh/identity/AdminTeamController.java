package com.exoticfresh.identity;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminTeamController {

    private final StaffManagementService staffService;
    private final SessionGuard sessionGuard;

    public AdminTeamController(StaffManagementService staffService, SessionGuard sessionGuard) {
        this.staffService = staffService;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping("/team")
    public List<StaffManagementService.StaffView> listTeam(HttpServletRequest request) {
        sessionGuard.requireSuperAdmin(request);
        return staffService.listAllStaff();
    }

    @PostMapping("/team")
    public StaffManagementService.StaffView createTeamMember(@RequestBody StaffManagementService.CreateStaffRequest req,
                                                             HttpServletRequest request) {
        sessionGuard.requireSuperAdmin(request);
        return staffService.createStaffMember(req);
    }

    @PutMapping("/team/{id}")
    public StaffManagementService.StaffView updateTeamMember(@PathVariable Long id,
                                                             @RequestBody StaffManagementService.UpdateStaffRequest req,
                                                             HttpServletRequest request) {
        sessionGuard.requireSuperAdmin(request);
        return staffService.updateStaffMember(id, req);
    }

    @GetMapping("/customers")
    public List<StaffManagementService.CustomerDirectoryView> listCustomers(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return staffService.listCustomers();
    }

    @GetMapping("/drivers")
    public List<StaffManagementService.StaffView> listDrivers(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return staffService.listActiveDrivers();
    }
}
