package io.github.priyanarora.qeue.eventservice.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;

@Entity
@Table(name = "events")
public class Event {
    /** The most seats an event, a registration type or a session may hold. */
    public static final int MAX_CAPACITY = 100_000;
    private static final String DRAFT_ONLY = "Only draft events can be changed";
    private static final String CANCELLED = "Cancelled events cannot be changed";
    private static final String ALREADY_STARTED = "Events that have already started cannot be published";
    private static final String ENDED = "Event has ended";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID organizerId;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private EventFormat eventFormat;

    @Column(nullable = false, length = 80)
    private String category;

    @Column(length = 500)
    private String bannerImageUrl;

    @Column(nullable = false, length = 160)
    private String venueName;

    @Column(nullable = false, length = 120)
    private String venueCity;

    @Column(nullable = false, length = 240)
    private String venueAddress;

    @Column(nullable = false, length = 80)
    private String timezone;

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    @Column(nullable = false)
    private int capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private EventStatus status = EventStatus.DRAFT;

    @Column(nullable = false)
    @CreationTimestamp
    private Instant createdAt;

    @Column(nullable = false)
    @UpdateTimestamp
    private Instant updatedAt;

    public UUID getId() {
        return id;
    }

    public UUID getOrganizerId() {
        return organizerId;
    }

    public void setOrganizerId(UUID organizerId) {
        this.organizerId = organizerId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public EventFormat getEventFormat() {
        return eventFormat;
    }

    public void setEventFormat(EventFormat eventFormat) {
        this.eventFormat = eventFormat;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getBannerImageUrl() {
        return bannerImageUrl;
    }

    public void setBannerImageUrl(String bannerImageUrl) {
        this.bannerImageUrl = bannerImageUrl;
    }

    public String getVenueName() {
        return venueName;
    }

    public void setVenueName(String venueName) {
        this.venueName = venueName;
    }

    public String getVenueCity() {
        return venueCity;
    }

    public void setVenueCity(String venueCity) {
        this.venueCity = venueCity;
    }

    public String getVenueAddress() {
        return venueAddress;
    }

    public void setVenueAddress(String venueAddress) {
        this.venueAddress = venueAddress;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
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

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public EventStatus getStatus() {
        return status;
    }

    public boolean isPublished() {
        return status == EventStatus.PUBLISHED;
    }

    public void requireDraft() {
        if (status != EventStatus.DRAFT) {
            throw new ResponseStatusException(CONFLICT, DRAFT_ONLY);
        }
    }

    /** Rejects one more child once the event already holds `cap` of them. */
    public static void requireRoomForOneMore(long count, int cap, String children) {
        if (count >= cap) {
            throw new ResponseStatusException(BAD_REQUEST, "An event holds at most " + cap + " " + children);
        }
    }

    public void requireNotCancelled() {
        if (status == EventStatus.CANCELLED) {
            throw new ResponseStatusException(CONFLICT, CANCELLED);
        }
    }

    public void publish(Instant now) {
        requireDraft();

        if (!startsAt.isAfter(now)) {
            throw new ResponseStatusException(CONFLICT, ALREADY_STARTED);
        }

        status = EventStatus.PUBLISHED;
    }

    /** Cancels the event and returns whether it was published, so other services must hear of it. */
    public boolean cancel(Instant now) {
        if (status == EventStatus.CANCELLED) {
            return false;
        }

        if (!endsAt.isAfter(now)) {
            throw new ResponseStatusException(CONFLICT, ENDED);
        }

        boolean wasPublished = isPublished();
        status = EventStatus.CANCELLED;
        return wasPublished;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
