package io.github.priyanarora.qeue.eventservice.agenda;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SpeakerRepository extends JpaRepository<Speaker, UUID> {
    List<Speaker> findByEventIdOrderByNameAsc(UUID eventId);

    Optional<Speaker> findByIdAndEventId(UUID id, UUID eventId);
}
