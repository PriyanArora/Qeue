package com.pm.registrationservice.model;

/** Mirrors event-service's QuestionType; an unknown value fails the SurveyPublished message. */
public enum QuestionType {
    TEXT,
    LONG_TEXT,
    YES_NO,
    RATING_1_TO_5
}
