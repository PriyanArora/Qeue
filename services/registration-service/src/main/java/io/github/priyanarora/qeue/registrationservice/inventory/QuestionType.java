package io.github.priyanarora.qeue.registrationservice.inventory;

/** Mirrors event-service's QuestionType; an unknown value fails the SurveyPublished message. */
public enum QuestionType {
    TEXT,
    LONG_TEXT,
    YES_NO,
    RATING_1_TO_5
}
