package com.pm.eventservice.repository;

import com.pm.eventservice.model.Survey;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SurveyRepository extends JpaRepository<Survey, UUID> {
    List<Survey> findByEventIdOrderByCreatedAtDesc(UUID eventId);

    Optional<Survey> findFirstByEventIdOrderByCreatedAtDesc(UUID eventId);
}
