package com.pm.registrationservice.model;

import jakarta.persistence.*;

import java.util.UUID;

/** An active registration question from the EventPublished snapshot (CAP-11). */
@Entity
@Table(name = "registration_question_inventory")
public class RegistrationQuestionInventory {
    @Id
    private UUID questionId;

    @Column(nullable = false)
    private UUID eventId;

    @Column(nullable = false)
    private boolean required;

    protected RegistrationQuestionInventory() {
    }

    public RegistrationQuestionInventory(UUID questionId, UUID eventId, boolean required) {
        this.questionId = questionId;
        this.eventId = eventId;
        this.required = required;
    }

    public UUID getQuestionId() {
        return questionId;
    }

    public UUID getEventId() {
        return eventId;
    }

    public boolean isRequired() {
        return required;
    }
}
