package io.github.priyanarora.qeue.eventservice.survey;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SurveyRepository extends JpaRepository<Survey, UUID> {
    List<Survey> findByEventIdOrderByCreatedAtDesc(UUID eventId);

    long countByEventId(UUID eventId);

    Optional<Survey> findFirstByEventIdOrderByCreatedAtDesc(UUID eventId);
}
