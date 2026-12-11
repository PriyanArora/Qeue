package io.github.priyanarora.qeue.registrationservice.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** A survey question from the SurveyPublished snapshot. */
@Entity
@Table(name = "survey_question_inventory")
public class SurveyQuestionInventory {
    @Id
    private UUID questionId;

    @Column(nullable = false)
    private UUID surveyId;

    @Column(nullable = false)
    private boolean required;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private QuestionType questionType;

    protected SurveyQuestionInventory() {
    }

    public UUID getQuestionId() {
        return questionId;
    }

    public UUID getSurveyId() {
        return surveyId;
    }

    public boolean isRequired() {
        return required;
    }

    public QuestionType getQuestionType() {
        return questionType;
    }
}
