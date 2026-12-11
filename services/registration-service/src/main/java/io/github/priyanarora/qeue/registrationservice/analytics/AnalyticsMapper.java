package io.github.priyanarora.qeue.registrationservice.analytics;

import io.github.priyanarora.qeue.registrationservice.inventory.EventInventory;

import java.util.List;

/** Maps registration counts to the analytics response. */
final class AnalyticsMapper {
    private AnalyticsMapper() {
    }

    static EventAnalyticsResponseDTO toAnalytics(EventInventory inventory, long confirmed, long cancelled,
            long checkIns, List<TypeCount> byType) {
        return new EventAnalyticsResponseDTO(
                inventory.getCapacity(),
                confirmed,
                cancelled,
                Math.max(0, inventory.getCapacity() - confirmed),
                checkIns,
                Math.max(0, confirmed - checkIns),
                byType.stream().map(AnalyticsMapper::toBreakdown).toList()
        );
    }

    static RegistrationTypeBreakdownDTO toBreakdown(TypeCount count) {
        return new RegistrationTypeBreakdownDTO(count.registrationTypeName(), count.confirmedCount());
    }
}
