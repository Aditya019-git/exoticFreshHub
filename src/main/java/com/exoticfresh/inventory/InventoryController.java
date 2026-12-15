package com.exoticfresh.inventory;

import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    public record StockAdjustRequest(Long productId, BigDecimal quantityUnits, String note) {}

    private final InventoryService service;
    private final SessionGuard sessionGuard;

    public InventoryController(InventoryService service, SessionGuard sessionGuard) {
        this.service = service;
        this.sessionGuard = sessionGuard;
    }

    @PostMapping("/farmer-receipt")
    public InventoryBalance recordReceipt(@RequestBody StockAdjustRequest req, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.recordFarmerReceipt(req.productId(), req.quantityUnits(), req.note());
    }

    @PostMapping("/wastage")
    public InventoryBalance recordWastage(@RequestBody StockAdjustRequest req, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.recordWastage(req.productId(), req.quantityUnits(), req.note());
    }

    @GetMapping("/movements")
    public List<StockMovement> movements(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.recentMovements();
    }
}
