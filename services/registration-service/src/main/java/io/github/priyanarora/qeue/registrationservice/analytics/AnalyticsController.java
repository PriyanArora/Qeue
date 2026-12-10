package io.github.priyanarora.qeue.registrationservice.analytics;

import io.github.priyanarora.qeue.registrationservice.web.CurrentUser;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api")
class AnalyticsController {
    private final AnalyticsService analyticsService;

    AnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/organizer/events/{eventId}/analytics")
    public EventAnalyticsResponseDTO analytics(@PathVariable UUID eventId, CurrentUser user) {
        return analyticsService.analytics(user.requireOrganizerId(), eventId);
    }
}
