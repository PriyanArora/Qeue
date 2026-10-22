package com.pm.eventservice.repository;

import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EventRepository extends JpaRepository<Event, UUID> {
    List<Event> findByStatusAndEndsAtAfterOrderByStartsAtAsc(EventStatus status, Instant endsAfter);

    List<Event> findByOrganizerIdOrderByStartsAtAsc(UUID organizerId);

    /** Every write that checks the event's status takes this lock, so publish's snapshot never misses a concurrent setup write (ADR 0004) and nothing is written after a cancel. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from Event event where event.id = :eventId")
    Optional<Event> findByIdForUpdate(@Param("eventId") UUID eventId);
}
