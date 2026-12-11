package io.github.priyanarora.qeue.registrationservice.survey;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface SurveySubmissionRepository extends JpaRepository<SurveySubmission, UUID> {
    boolean existsBySurveyIdAndAttendeeId(UUID surveyId, UUID attendeeId);

    Page<SurveySubmission> findByEventIdAndSurveyId(UUID eventId, UUID surveyId, Pageable page);
}
