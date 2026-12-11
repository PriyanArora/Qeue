package io.github.priyanarora.qeue.eventservice.event;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {
    Page<Event> findByStatusAndEndsAtAfter(EventStatus status, Instant endsAfter, Pageable page);

    Page<Event> findByOrganizerId(UUID organizerId, Pageable page);

    /** Every status-checked write takes this lock, so publish sees every setup write and none follows a cancel. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from Event event where event.id = :eventId")
    Optional<Event> findByIdForUpdate(@Param("eventId") UUID eventId);

    // Named by entity, so the event package needs no import from agenda
    @Query("""
            select count(session) > 0 from EventSession session
            where session.eventId = :eventId and session.startsAt < :startsAt
            """)
    boolean hasSessionStartingBefore(@Param("eventId") UUID eventId, @Param("startsAt") Instant startsAt);

    @Query("""
            select count(session) > 0 from EventSession session
            where session.eventId = :eventId and session.endsAt > :endsAt
            """)
    boolean hasSessionEndingAfter(@Param("eventId") UUID eventId, @Param("endsAt") Instant endsAt);
}
