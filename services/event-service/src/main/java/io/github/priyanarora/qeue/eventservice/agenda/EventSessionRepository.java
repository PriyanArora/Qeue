package io.github.priyanarora.qeue.eventservice.agenda;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventSessionRepository extends JpaRepository<EventSession, UUID> {
    List<EventSession> findByEventIdOrderByStartsAtAsc(UUID eventId);

    List<EventSession> findByEventIdAndStatusOrderByStartsAtAsc(UUID eventId, SessionStatus status);

    Optional<EventSession> findByIdAndEventId(UUID id, UUID eventId);
}
