package com.exoticfresh.inventory;

import com.exoticfresh.identity.AppUser;
import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/stock-alerts")
public class StockAlertController {

    private final InventoryService inventoryService;
    private final SessionGuard sessionGuard;

    public StockAlertController(InventoryService inventoryService, SessionGuard sessionGuard) {
        this.inventoryService = inventoryService;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping("/mine")
    public List<Long> listMyAlerts(HttpServletRequest request) {
        return sessionGuard.currentUser(request)
                .map(u -> inventoryService.listMyPendingAlertProductIds(u.getId()))
                .orElse(List.of());
    }

    @PostMapping("/{productId}")
    public Map<String, Object> subscribe(@PathVariable Long productId, HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        inventoryService.subscribeBackInStock(productId, user);
        return Map.of(
                "subscribed", true,
                "productId", productId,
                "message", "We'll message you on WhatsApp as soon as fresh stock arrives!"
        );
    }
}
