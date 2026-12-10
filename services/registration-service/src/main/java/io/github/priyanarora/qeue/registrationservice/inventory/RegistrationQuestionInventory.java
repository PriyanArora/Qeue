package io.github.priyanarora.qeue.registrationservice.inventory;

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
