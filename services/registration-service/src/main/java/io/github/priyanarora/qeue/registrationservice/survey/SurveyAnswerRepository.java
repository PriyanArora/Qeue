package io.github.priyanarora.qeue.registrationservice.survey;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SurveyAnswerRepository extends JpaRepository<SurveyAnswer, UUID> {
    List<SurveyAnswer> findBySubmissionIdIn(Collection<UUID> submissionIds);
}
