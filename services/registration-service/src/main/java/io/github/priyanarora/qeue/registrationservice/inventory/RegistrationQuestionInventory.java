package io.github.priyanarora.qeue.registrationservice.inventory;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/** An active registration question from the EventPublished snapshot. */
@Entity
@Table(name = "registration_question_inventory")
public class RegistrationQuestionInventory {
    @Id
    private UUID questionId;

    @Column(nullable = false)
    private UUID eventId;

    @Column(nullable = false)
    private boolean required;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private QuestionType questionType;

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

    public QuestionType getQuestionType() {
        return questionType;
    }
}
