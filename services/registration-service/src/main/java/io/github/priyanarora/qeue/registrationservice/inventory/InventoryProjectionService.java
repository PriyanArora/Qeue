package io.github.priyanarora.qeue.registrationservice.inventory;

import io.github.priyanarora.qeue.registrationservice.config.RegistrationRabbitConfig;
import io.github.priyanarora.qeue.registrationservice.outbox.RegistrationOutbox;
import io.github.priyanarora.qeue.registrationservice.registration.Registration;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRepository;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Applies event-service messages to the local inventory, under the same lock order as register and cancel. */
@Service
class InventoryProjectionService {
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
        EventInventory inventory = lockInventory(message);

        if (inventory.getEventStatus() == EventStatus.CANCELLED) {
            // CANCELLED is terminal, so a late or replayed EventPublished must not reopen it
            log.info("Ignored event inventory action=event_published reason=already_cancelled eventId={}",
                    message.eventId());
            return;
        }

        projectInventory(inventory, message);
        upsertRegistrationTypes(message);
        upsertQuestions(message);
        log.info("Projected event inventory action=event_published eventId={}", message.eventId());
    }

    /** Cancels the inventory, its types and every CONFIRMED registration, in the shared lock order. */
    @Transactional
    public void handleCancelled(EventInventoryMessage message) {
        // A cancel is sent only after its EventPublished, so a missing row means that message is still on its way
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(message.eventId())
                .orElseThrow(() -> new IllegalStateException("No event inventory for EventCancelled eventId="
                        + message.eventId()));
        inventory.setEventStatus(EventStatus.CANCELLED);
        Map<UUID, RegistrationTypeInventory> typeInventories = typeInventoryRepository
                .findByEventIdForUpdate(message.eventId())
                .stream()
                .collect(Collectors.toMap(RegistrationTypeInventory::getRegistrationTypeId, Function.identity()));

        for (RegistrationTypeInventory typeInventory : typeInventories.values()) {
            typeInventory.setActive(false);
        }

        int cancelled = cancelConfirmedRegistrations(inventory, typeInventories);
        log.info("Projected event inventory action=event_cancelled eventId={} cancelledRegistrations={}",
                message.eventId(), cancelled);
    }

    /** The latest SurveyPublished is the survey that takes answers. */
    @Transactional
    public void handleSurveyPublished(EventInventoryMessage message) {
        // SurveyPublished leaves the outbox after EventPublished, so a missing row is a real fault to retry
        EventInventory inventory = inventoryRepository.findByEventIdForUpdate(message.eventId())
                .orElseThrow(() -> new IllegalStateException("No event inventory for SurveyPublished eventId="
                        + message.eventId()));
        upsertSurveyQuestions(message);
        inventory.setActiveSurveyId(message.surveyId());
        log.info("Projected event inventory action=survey_published eventId={} surveyId={}", message.eventId(),
                message.surveyId());
    }

    /** The EventCancelled cascade, run under the caller's event and type locks, and a replay finds nothing to do. */
    private int cancelConfirmedRegistrations(EventInventory inventory,
                                             Map<UUID, RegistrationTypeInventory> typeInventories) {
        List<Registration> confirmed = registrationRepository.findByEventIdAndStatus(inventory.getEventId(),
                RegistrationStatus.CONFIRMED);
        Instant now = Instant.now();

        for (Registration registration : confirmed) {
            registration.cancel(now);
            inventory.releaseSeat();

            if (registration.getRegistrationTypeId() != null) {
                typeInventories.get(registration.getRegistrationTypeId()).releaseSeat();
            }

            outbox.add(registration, inventory, "RegistrationCancelled",
                    RegistrationRabbitConfig.REGISTRATION_CANCELLED_ROUTING_KEY, "EVENT_CANCELLED");
        }

        return confirmed.size();
    }

    // Same lock order as register and cancel, so a message waits for the lock instead of failing
    private EventInventory lockInventory(EventInventoryMessage message) {
        return inventoryRepository.findByEventIdForUpdate(message.eventId())
                .orElseGet(EventInventory::new);
    }

    private void projectInventory(EventInventory inventory, EventInventoryMessage message) {
        inventory.setEventId(message.eventId());
        inventory.setOrganizerId(message.organizerId());
        inventory.setTitle(message.title());
        inventory.setStartsAt(message.startsAt());
        inventory.setVenueName(message.venueName());
        inventory.setTimezone(message.timezone());
        inventory.setCapacity(message.capacity());
        inventory.setEventStatus(EventStatus.PUBLISHED);

        inventoryRepository.save(inventory);
    }

    private void upsertRegistrationTypes(EventInventoryMessage message) {
        for (EventInventoryMessage.RegistrationTypeProjection projection : message.registrationTypes()) {
            RegistrationTypeInventory inventory = typeInventoryRepository
                    .findByRegistrationTypeIdForUpdate(projection.registrationTypeId())
                    .orElseGet(RegistrationTypeInventory::new);
            inventory.setRegistrationTypeId(projection.registrationTypeId());
            inventory.setEventId(message.eventId());
            inventory.setName(projection.name());
            inventory.setCapacity(projection.capacity());
            inventory.setActive(true);
            typeInventoryRepository.save(inventory);
        }
    }

    // Setup is frozen at publish, so a replay carries the same questions and an upsert is enough
    private void upsertQuestions(EventInventoryMessage message) {
        for (EventInventoryMessage.QuestionProjection question : message.registrationQuestions()) {
            questionInventoryRepository.insertIfAbsent(question.questionId(), message.eventId(), question.required(),
                    question.questionType().name());
        }
    }

    // A survey cannot be edited after creation, so a replay carries the same questions and an upsert is enough.
    private void upsertSurveyQuestions(EventInventoryMessage message) {
        for (EventInventoryMessage.SurveyQuestionProjection question : message.questions()) {
            surveyQuestionInventoryRepository.insertIfAbsent(
                    question.questionId(), message.surveyId(), question.required(), question.questionType().name());
        }
    }
}
