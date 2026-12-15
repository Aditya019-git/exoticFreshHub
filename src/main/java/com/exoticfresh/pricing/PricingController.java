package com.exoticfresh.pricing;

import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/pricing")
public class PricingController {

    public record PreviewRequest(List<PricingService.CartLineInput> items) {}

    private final PricingService service;
    private final SessionGuard sessionGuard;

    public PricingController(PricingService service, SessionGuard sessionGuard) {
        this.service = service;
        this.sessionGuard = sessionGuard;
    }

    @PostMapping("/preview")
    public PricingService.CartPricingSummary previewCart(@RequestBody PreviewRequest req) {
        return service.evaluateCart(req.items());
    }

    @GetMapping("/rules")
    public List<WholesaleRule> listRules() {
        return service.listRules();
    }

    @PostMapping("/rules")
    public WholesaleRule saveRule(@RequestBody WholesaleRule rule, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return service.saveRule(rule);
    }

    @DeleteMapping("/rules/{id}")
    public void deleteRule(@PathVariable Long id, HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        service.deleteRule(id);
    }
}
