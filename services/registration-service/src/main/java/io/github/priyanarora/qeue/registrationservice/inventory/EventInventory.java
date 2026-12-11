package io.github.priyanarora.qeue.registrationservice.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;

@Entity
@Table(name = "event_inventory")
public class EventInventory {
    @Id
    private UUID eventId;

    @Column(nullable = false)
    private String title;

    @Column
    private UUID organizerId;

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    @Column(length = 160)
    private String venueName;

    @Column(nullable = false, length = 80)
    private String timezone;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int confirmedCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EventStatus eventStatus;

    private UUID activeSurveyId;

    public UUID getEventId() {
        return eventId;
    }

    public void setEventId(UUID eventId) {
        this.eventId = eventId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public UUID getOrganizerId() {
        return organizerId;
    }

    public void setOrganizerId(UUID organizerId) {
        this.organizerId = organizerId;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public void setStartsAt(Instant startsAt) {
        this.startsAt = startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public void setEndsAt(Instant endsAt) {
        this.endsAt = endsAt;
    }

    public String getVenueName() {
        return venueName;
    }

    public void setVenueName(String venueName) {
        this.venueName = venueName;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public int getConfirmedCount() {
        return confirmedCount;
    }

    /** Registration is open while the event is published and has not started. */
    public void requireOpen(Instant now) {
        if (eventStatus != EventStatus.PUBLISHED) {
            throw new ResponseStatusException(CONFLICT, "Event is not available for registration");
        }

        if (!startsAt.isAfter(now)) {
            throw new ResponseStatusException(CONFLICT, "Registration is closed");
        }
    }

    /** Nothing about the event changes once its end has passed. */
    public void requireNotEnded(Instant now) {
        if (!endsAt.isAfter(now)) {
            throw new ResponseStatusException(CONFLICT, "Event has ended");
        }
    }

    public void takeSeat() {
        if (seatsLeft() <= 0) {
            throw new ResponseStatusException(CONFLICT, "Event is sold out");
        }

        confirmedCount++;
    }

    // No clamp: a release below 0 breaks the CHECK, so drift fails loudly instead of hiding
    public void releaseSeat() {
        confirmedCount--;
    }

    public EventStatus getEventStatus() {
        return eventStatus;
    }

    public void setEventStatus(EventStatus eventStatus) {
        this.eventStatus = eventStatus;
    }

    public UUID getActiveSurveyId() {
        return activeSurveyId;
    }

    public void setActiveSurveyId(UUID activeSurveyId) {
        this.activeSurveyId = activeSurveyId;
    }

    public int seatsLeft() {
        return capacity - confirmedCount;
    }
}
