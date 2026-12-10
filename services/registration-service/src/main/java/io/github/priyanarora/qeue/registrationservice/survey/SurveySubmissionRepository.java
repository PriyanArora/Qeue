package io.github.priyanarora.qeue.registrationservice.survey;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SurveySubmissionRepository extends JpaRepository<SurveySubmission, UUID> {
    boolean existsBySurveyIdAndAttendeeId(UUID surveyId, UUID attendeeId);

    List<SurveySubmission> findByEventIdAndSurveyIdOrderBySubmittedAtDesc(UUID eventId, UUID surveyId);
}
