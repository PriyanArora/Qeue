package com.pm.registrationservice.service;

import com.pm.registrationservice.config.RegistrationRabbitConfig;
import com.pm.registrationservice.messaging.EventInventoryMessage;
import com.pm.registrationservice.model.EventInventory;
import com.pm.registrationservice.model.EventStatus;
import com.pm.registrationservice.model.Registration;
import com.pm.registrationservice.model.RegistrationQuestionInventory;
import com.pm.registrationservice.model.RegistrationStatus;
import com.pm.registrationservice.model.RegistrationTypeInventory;
import com.pm.registrationservice.model.SurveyQuestionInventory;
import com.pm.registrationservice.repository.EventInventoryRepository;
import com.pm.registrationservice.repository.RegistrationQuestionInventoryRepository;
import com.pm.registrationservice.repository.RegistrationRepository;
import com.pm.registrationservice.repository.RegistrationTypeInventoryRepository;
import com.pm.registrationservice.repository.SurveyQuestionInventoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Applies event-service messages to the local inventory, under the same lock order as register and cancel (CAP-2). */
@Service
public class InventoryProjectionService {
    private static final Logger log = LoggerFactory.getLogger(InventoryProjectionService.class);

    private final EventInventoryRepository inventoryRepository;
    private final RegistrationTypeInventoryRepository typeInventoryRepository;
    private final RegistrationQuestionInventoryRepository questionInventoryRepository;
    private final SurveyQuestionInventoryRepository surveyQuestionInventoryRepository;
    private final RegistrationRepository registrationRepository;
    private final RegistrationOutbox outbox;

    public InventoryProjectionService(EventInventoryRepository inventoryRepository,
                                      RegistrationTypeInventoryRepository typeInventoryRepository,
                                      RegistrationQuestionInventoryRepository questionInventoryRepository,
                                      SurveyQuestionInventoryRepository surveyQuestionInventoryRepository,
                                      RegistrationRepository registrationRepository,
                                      RegistrationOutbox outbox) {
        this.inventoryRepository = inventoryRepository;
        this.typeInventoryRepository = typeInventoryRepository;
        this.questionInventoryRepository = questionInventoryRepository;
        this.surveyQuestionInventoryRepository = surveyQuestionInventoryRepository;
        this.registrationRepository = registrationRepository;
        this.outbox = outbox;
    }

    @Transactional
    public void handlePublished(EventInventoryMessage message) {
        validateEventMessage(message);
        EventInventory inventory = lockInventory(message);
        if (inventory.getEventStatus() == EventStatus.CANCELLED) {
            // CANCELLED is terminal: a late or replayed EventPublished must not reopen it (CAP-17).
            log.info("Ignored event inventory action=event_published reason=already_cancelled eventId={}", message.eventId());
            return;
        }
        projectInventory(inventory, message, EventStatus.PUBLISHED);
        upsertRegistrationTypes(message);
        upsertQuestions(message);
        log.info("Projected event inventory action=event_published eventId={}", message.eventId());
    }

    /** Cancels the inventory, its types and every CONFIRMED registration, under the CAP-2 lock order (CXL-6 to CXL-9). */
    @Transactional
    public void handleCancelled(EventInventoryMessage message) {
        validateEventMessage(message);
        EventInventory inventory = lockInventory(message);
        projectInventory(inventory, message, EventStatus.CANCELLED);
        inventory.setConfirmedCount(0);
        for (RegistrationTypeInventory typeInventory : typeInventoryRepository.findByEventIdForUpdate(message.eventId())) {
            typeInventory.setActive(false);
            typeInventory.setConfirmedCount(0);
        }
        int cancelled = cancelConfirmedRegistrations(inventory);
        log.info("Projected event inventory action=event_cancelled eventId={} cancelledRegistrations={}", message.eventId(), cancelled);
    }

    /** The latest SurveyPublished is the survey that takes answers (CAP-18). */
    @Transactional
    public void handleSurveyPublished(EventInventoryMessage message) {
        if (message.surveyId() == null) {
            throw new IllegalArgumentException("SurveyPublished message requires surveyId");
        }
        // SurveyPublished leaves the outbox after EventPublished, so a missing row is a real fault: retry, then dead-letter.
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(message.eventId())
                .orElseThrow(() -> new IllegalStateException("No event inventory for SurveyPublished eventId=" + message.eventId()));
        upsertSurveyQuestions(message);
        inventory.setActiveSurveyId(message.surveyId());
        log.info("Projected event inventory action=survey_published eventId={} surveyId={}", message.eventId(), message.surveyId());
    }

    /**
     * EventCancelled cascade (CXL-7, CXL-8). The caller already holds the event and type locks (CAP-2)
     * and zeroes their counts. A replay finds nothing CONFIRMED, so it writes nothing (CXL-9).
     */
    private int cancelConfirmedRegistrations(EventInventory inventory) {
        List<Registration> confirmed = registrationRepository.findByEventIdAndStatus(inventory.getEventId(), RegistrationStatus.CONFIRMED);
        Instant now = Instant.now();
        for (Registration registration : confirmed) {
            registration.setStatus(RegistrationStatus.CANCELLED);
            registration.setCancelledAt(now);
            outbox.add(registration, inventory, "RegistrationCancelled", RegistrationRabbitConfig.REGISTRATION_CANCELLED_ROUTING_KEY, "EVENT_CANCELLED");
        }
        return confirmed.size();
    }

    private void validateEventMessage(EventInventoryMessage message) {
        if (message.title() == null || message.title().isBlank()) {
            throw new IllegalArgumentException("Event inventory message requires title");
        }
        if (message.organizerId() == null) {
            throw new IllegalArgumentException("Event inventory message requires organizerId");
        }
        if (message.startsAt() == null) {
            throw new IllegalArgumentException("Event inventory message requires startsAt");
        }
        if (message.capacity() == null || message.capacity() < 1) {
            throw new IllegalArgumentException("Event inventory message requires positive capacity");
        }
    }

    // Same lock order as register and cancel (CAP-2), so a message waits instead of failing on @Version.
    private EventInventory lockInventory(EventInventoryMessage message) {
        return inventoryRepository.findByEventIdForUpdate(message.eventId())
                .orElseGet(EventInventory::new);
    }

    private void projectInventory(EventInventory inventory, EventInventoryMessage message, EventStatus status) {
        boolean newInventory = inventory.getEventId() == null;

        inventory.setEventId(message.eventId());
        inventory.setOrganizerId(message.organizerId());
        inventory.setTitle(message.title());
        inventory.setStartsAt(message.startsAt());
        inventory.setVenueName(message.venueName());
        inventory.setTimezone(message.timezone());
        inventory.setCapacity(message.capacity());
        inventory.setConfirmedCount(newInventory ? 0 : inventory.getConfirmedCount());
        inventory.setEventStatus(status);

        inventoryRepository.save(inventory);
    }

    private void upsertRegistrationTypes(EventInventoryMessage message) {
        if (message.registrationTypes() == null) {
            throw new IllegalArgumentException("EventPublished message requires registrationTypes");
        }
        for (EventInventoryMessage.RegistrationTypeProjection projection : message.registrationTypes()) {
            if (projection.registrationTypeId() == null || projection.name() == null
                    || projection.capacity() == null || projection.active() == null) {
                throw new IllegalArgumentException("Event inventory registration type requires registrationTypeId, name, capacity and active");
            }
            RegistrationTypeInventory inventory = typeInventoryRepository.findByRegistrationTypeIdForUpdate(projection.registrationTypeId())
                    .orElseGet(RegistrationTypeInventory::new);
            boolean newInventory = inventory.getRegistrationTypeId() == null;
            inventory.setRegistrationTypeId(projection.registrationTypeId());
            inventory.setEventId(message.eventId());
            inventory.setName(projection.name());
            inventory.setCapacity(projection.capacity());
            inventory.setConfirmedCount(newInventory ? 0 : inventory.getConfirmedCount());
            inventory.setActive(projection.active());
            typeInventoryRepository.save(inventory);
        }
    }

    // Setup is frozen at publish (ADR 0004), so a replay carries the same questions and an upsert is enough.
    private void upsertQuestions(EventInventoryMessage message) {
        if (message.registrationQuestions() == null) {
            throw new IllegalArgumentException("EventPublished message requires registrationQuestions");
        }
        for (EventInventoryMessage.QuestionProjection question : message.registrationQuestions()) {
            if (question.questionId() == null || question.required() == null) {
                throw new IllegalArgumentException("Event inventory question requires questionId and required");
            }
            questionInventoryRepository.save(new RegistrationQuestionInventory(
                    question.questionId(), message.eventId(), question.required()));
        }
    }

    // A survey cannot be edited after creation, so a replay carries the same questions and an upsert is enough.
    private void upsertSurveyQuestions(EventInventoryMessage message) {
        if (message.questions() == null) {
            throw new IllegalArgumentException("SurveyPublished message requires questions");
        }
        for (EventInventoryMessage.SurveyQuestionProjection question : message.questions()) {
            if (question.questionId() == null || question.required() == null || question.questionType() == null) {
                throw new IllegalArgumentException("Survey question requires questionId, required and questionType");
            }
            surveyQuestionInventoryRepository.save(new SurveyQuestionInventory(
                    question.questionId(), message.surveyId(), question.required(), question.questionType()));
        }
    }
}
