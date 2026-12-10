package com.pm.registrationservice.repository;

import com.pm.registrationservice.model.SurveyQuestionInventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SurveyQuestionInventoryRepository extends JpaRepository<SurveyQuestionInventory, UUID> {
    List<SurveyQuestionInventory> findBySurveyId(UUID surveyId);

    /** A replay carries the same question, so the conflict is ignored; no SELECT per question, unlike save() on an assigned id. */
    @Modifying
    @Query(value = """
            INSERT INTO survey_question_inventory (question_id, survey_id, required, question_type)
            VALUES (:questionId, :surveyId, :required, :questionType)
            ON CONFLICT (question_id) DO NOTHING
            """, nativeQuery = true)
    void insertIfAbsent(@Param("questionId") UUID questionId, @Param("surveyId") UUID surveyId,
                        @Param("required") boolean required, @Param("questionType") String questionType);
}
