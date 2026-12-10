package io.github.priyanarora.qeue.eventservice.event;

/** Maps events to their responses. */
final class EventMapper {
    private EventMapper() {
    }

    static EventSummaryResponseDTO toSummary(Event event) {
        return new EventSummaryResponseDTO(
                event.getId(),
                event.getTitle(),
                event.getEventFormat(),
                event.getCategory(),
                event.getBannerImageUrl(),
                event.getVenueName(),
                event.getVenueCity(),
                event.getVenueAddress(),
                event.getTimezone(),
                event.getStartsAt(),
                event.getEndsAt(),
                event.getCapacity(),
                event.getStatus()
        );
    }

    static EventDetailResponseDTO toDetail(Event event) {
        return new EventDetailResponseDTO(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getEventFormat(),
                event.getCategory(),
                event.getBannerImageUrl(),
                event.getVenueName(),
                event.getVenueCity(),
                event.getVenueAddress(),
                event.getTimezone(),
                event.getStartsAt(),
                event.getEndsAt(),
                event.getCapacity(),
                event.getStatus(),
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }
}
