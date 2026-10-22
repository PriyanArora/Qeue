package com.pm.registrationservice.model;

import jakarta.persistence.*;

import java.util.UUID;

/** A survey question from the SurveyPublished snapshot (CAP-12). */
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

    public SurveyQuestionInventory(UUID questionId, UUID surveyId, boolean required, QuestionType questionType) {
        this.questionId = questionId;
        this.surveyId = surveyId;
        this.required = required;
        this.questionType = questionType;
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
