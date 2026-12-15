package com.exoticfresh.delivery;

import com.exoticfresh.identity.AuthService;
import com.exoticfresh.identity.SessionGuard;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/delivery")
public class DeliveryController {

    public record UpdateProviderReq(boolean enabled, boolean simulateFailure, int priorityOrder) {}

    private final DeliveryOrchestratorService orchestrator;
    private final SessionGuard sessionGuard;

    public DeliveryController(DeliveryOrchestratorService orchestrator, SessionGuard sessionGuard) {
        this.orchestrator = orchestrator;
        this.sessionGuard = sessionGuard;
    }

    @GetMapping("/providers")
    public List<DeliveryProviderConfig> listProviders(HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return orchestrator.listProviders();
    }

    @PutMapping("/providers/{id}")
    public DeliveryProviderConfig updateProvider(@PathVariable Long id,
                                                 @RequestBody UpdateProviderReq req,
                                                 HttpServletRequest request) {
        sessionGuard.requireStaff(request);
        return orchestrator.updateProvider(id, req.enabled(), req.simulateFailure(), req.priorityOrder());
    }

    @GetMapping("/quotes")
    public List<DeliveryQuote> estimateQuotes(@RequestParam(defaultValue = "Kothrud") String puneArea,
                                              @RequestParam(required = false) Double lat,
                                              @RequestParam(required = false) Double lng,
                                              @RequestParam(defaultValue = "5") BigDecimal weightKg,
                                              @RequestParam(defaultValue = "false") boolean includeInternal) {
        double[] coords = (lat != null && lng != null)
                ? new double[]{lat, lng}
                : AuthService.areaCoordinates(puneArea);
        return orchestrator.estimateAllQuotes(coords[0], coords[1], weightKg, includeInternal);
    }
}
