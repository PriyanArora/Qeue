package com.pm.eventservice.repository;

import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface EventRepository extends JpaRepository<Event, UUID> {
    List<Event> findByStatusOrderByStartsAtAsc(EventStatus status);

    List<Event> findByOrganizerIdOrderByStartsAtAsc(UUID organizerId);

    /** Setup writes and publish take this lock, so publish's snapshot never misses a concurrent setup write (ADR 0004). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from Event event where event.id = :eventId")
    Optional<Event> findByIdForUpdate(@Param("eventId") UUID eventId);
}
