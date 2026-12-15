package com.exoticfresh.settings;

import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final BusinessSettingsService service;
    private final SessionGuard sessionGuard;

    public SettingsController(BusinessSettingsService service, SessionGuard sessionGuard) {
        this.service = service;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping
    public BusinessSettings getSettings() {
        return service.getSettings();
    }

    @PutMapping
    public BusinessSettings updateSettings(@RequestBody BusinessSettings updated, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.updateSettings(updated);
    }
}
