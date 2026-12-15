package com.exoticfresh.notifications;

import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/notifications/whatsapp")
public class NotificationController {

    private final WhatsAppNotificationService service;
    private final SessionGuard sessionGuard;

    public NotificationController(WhatsAppNotificationService service, SessionGuard sessionGuard) {
        this.service = service;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping
    public List<WhatsAppMessageLog> recentMessages(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.getRecentMessages();
    }
}
