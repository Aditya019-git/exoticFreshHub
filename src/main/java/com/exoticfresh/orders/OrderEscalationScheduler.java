package com.exoticfresh.orders;

import com.exoticfresh.settings.BusinessSettings;
import com.exoticfresh.settings.BusinessSettingsService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Background scheduler (replaces paid Redis/worker infra on Day 1).
 * Checks unreviewed bulk/wholesale orders every 60 seconds and triggers the WhatsApp escalation ladder.
 */
@Component
public class OrderEscalationScheduler {

    private final OrderRepository orderRepo;
    private final OrderService orderService;
    private final BusinessSettingsService settingsService;

    public OrderEscalationScheduler(OrderRepository orderRepo,
                                    OrderService orderService,
                                    BusinessSettingsService settingsService) {
        this.orderRepo = orderRepo;
        this.orderService = orderService;
        this.settingsService = settingsService;
    }

    @Scheduled(initialDelay = 15_000, fixedDelay = 60_000)
    public void checkUnreviewedBulkOrders() {
        BusinessSettings settings = settingsService.getSettings();
        Instant now = Instant.now();
        List<CustomerOrder> all = orderRepo.findAllByOrderByCreatedAtDesc();

        for (CustomerOrder o : all) {
            if (!List.of("PENDING_NEXT_DAY_STOCK", "PENDING_PACKING_CONFIRMATION", "READY_FOR_DISPATCH").contains(o.getStatus())) continue;
            long minutesWaiting = Duration.between(o.getCreatedAt(), now).toMinutes();

            if (o.getEscalationLevel() == 0 && minutesWaiting >= settings.getBulkReviewReminderMinutes()) {
                orderService.escalateUnreviewedOrder(o.getId());
            } else if (o.getEscalationLevel() == 1 && minutesWaiting >= settings.getBulkReviewEscalationMinutes()) {
                orderService.escalateUnreviewedOrder(o.getId());
            }
        }
    }
}
