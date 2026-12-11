package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.outbox.EventMessagePayload.EventCancelledMessage;
import io.github.priyanarora.qeue.eventservice.outbox.EventMessagePayload.EventPublishedMessage;
import io.github.priyanarora.qeue.eventservice.outbox.EventMessagePayload.QuestionProjection;
import io.github.priyanarora.qeue.eventservice.outbox.EventMessagePayload.RegistrationTypeProjection;
import io.github.priyanarora.qeue.eventservice.outbox.EventMessagePayload.SurveyPublishedMessage;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationQuestionRepository;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationTypeRepository;
import io.github.priyanarora.qeue.eventservice.survey.Survey;
import io.github.priyanarora.qeue.eventservice.survey.SurveyQuestionRepository;
import io.github.priyanarora.qeue.eventservice.survey.SurveyRepository;
import io.github.priyanarora.qeue.eventservice.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

/** The one writer of outbox rows, run inside the caller's transaction so state and message commit together. */
@Component
public class EventOutbox {
    private final EventOutboxRepository outboxRepository;
    private final RegistrationTypeRepository typeRepository;
    private final RegistrationQuestionRepository questionRepository;
    private final SurveyRepository surveyRepository;
    private final SurveyQuestionRepository surveyQuestionRepository;
    private final ObjectMapper objectMapper;

    EventOutbox(EventOutboxRepository outboxRepository,
                RegistrationTypeRepository typeRepository,
                RegistrationQuestionRepository questionRepository,
                SurveyRepository surveyRepository,
                SurveyQuestionRepository surveyQuestionRepository,
                ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.typeRepository = typeRepository;
        this.questionRepository = questionRepository;
        this.surveyRepository = surveyRepository;
        this.surveyQuestionRepository = surveyQuestionRepository;
        this.objectMapper = objectMapper;
    }

    public void eventPublished(Event event) {
        List<RegistrationTypeProjection> types = typeRepository
                .findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId())
                .stream()
                .map(type -> new RegistrationTypeProjection(type.getId(), type.getName(), type.getCapacity()))
                .toList();
        List<QuestionProjection> questions = questionRepository
                .findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId())
                .stream()
                .map(question -> new QuestionProjection(
                        question.getId(), question.isRequired(), question.getQuestionType()))
                .toList();
        save(event.getId(), new EventPublishedMessage(EventMessage.EVENT_PUBLISHED, event.getId(),
                event.getOrganizerId(), event.getTitle(), event.getStartsAt(), event.getEndsAt(), event.getCapacity(),
                event.getVenueName(), event.getTimezone(), types, questions));
        // Written after EventPublished so registration-service never sees a survey for an unknown event
        surveyRepository.findFirstByEventIdOrderByCreatedAtDesc(event.getId())
                .ifPresent(this::surveyPublished);
    }

    public void eventCancelled(Event event) {
        save(event.getId(), new EventCancelledMessage(EventMessage.EVENT_CANCELLED, event.getId()));
    }

    public void surveyPublished(Survey survey) {
        List<QuestionProjection> questions = surveyQuestionRepository
                .findBySurveyIdInOrderBySortOrderAsc(List.of(survey.getId()))
                .stream()
                .map(question -> new QuestionProjection(
                        question.getId(), question.isRequired(), question.getQuestionType()))
                .toList();
        save(survey.getEventId(), new SurveyPublishedMessage(EventMessage.SURVEY_PUBLISHED, survey.getEventId(),
                survey.getId(), questions));
    }

    private void save(UUID aggregateId, EventMessagePayload payload) {
        EventOutboxMessage message = new EventOutboxMessage();
        message.setAggregateId(aggregateId);
        message.setEventType(payload.eventType().eventType());
        message.setRoutingKey(payload.eventType().routingKey());
        message.setPayloadJson(objectMapper.writeValueAsString(payload));
        message.setStatus(OutboxStatus.PENDING);
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }
}
