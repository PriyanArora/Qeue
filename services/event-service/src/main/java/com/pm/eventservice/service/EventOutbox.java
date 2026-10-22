package com.pm.eventservice.service;

import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventOutboxMessage;
import com.pm.eventservice.model.OutboxStatus;
import com.pm.eventservice.model.Survey;
import com.pm.eventservice.repository.EventOutboxRepository;
import com.pm.eventservice.repository.RegistrationQuestionRepository;
import com.pm.eventservice.repository.RegistrationTypeRepository;
import com.pm.eventservice.repository.SurveyQuestionRepository;
import com.pm.eventservice.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.pm.eventservice.config.EventRabbitConfig.SURVEY_PUBLISHED_ROUTING_KEY;

/** The one writer of outbox rows; runs inside the caller's transaction so state and message commit together. */
@Component
class EventOutbox {
    private final EventOutboxRepository outboxRepository;
    private final RegistrationTypeRepository typeRepository;
    private final RegistrationQuestionRepository questionRepository;
    private final SurveyQuestionRepository surveyQuestionRepository;
    private final ObjectMapper objectMapper;

    EventOutbox(EventOutboxRepository outboxRepository,
                RegistrationTypeRepository typeRepository,
                RegistrationQuestionRepository questionRepository,
                SurveyQuestionRepository surveyQuestionRepository,
                ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.typeRepository = typeRepository;
        this.questionRepository = questionRepository;
        this.surveyQuestionRepository = surveyQuestionRepository;
        this.objectMapper = objectMapper;
    }

    void eventMessage(Event event, String eventType, String routingKey) {
        save(event.getId(), eventType, routingKey, toEventPayload(event, eventType));
    }

    void surveyPublished(Survey survey) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", "SurveyPublished");
        payload.put("eventId", survey.getEventId());
        payload.put("surveyId", survey.getId());
        payload.put("questions", surveyQuestionRepository.findBySurveyIdInOrderBySortOrderAsc(List.of(survey.getId())).stream()
                .map(question -> Map.of(
                        "questionId", question.getId(),
                        "required", question.isRequired(),
                        "questionType", question.getQuestionType().name()
                ))
                .toList());
        save(survey.getEventId(), "SurveyPublished", SURVEY_PUBLISHED_ROUTING_KEY, payload);
    }

    private void save(UUID aggregateId, String eventType, String routingKey, Map<String, Object> payload) {
        EventOutboxMessage message = new EventOutboxMessage();
        message.setAggregateId(aggregateId);
        message.setEventType(eventType);
        message.setRoutingKey(routingKey);
        message.setPayloadJson(toJson(payload));
        message.setStatus(OutboxStatus.PENDING);
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }

    private Map<String, Object> toEventPayload(Event event, String eventType) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", eventType);
        payload.put("eventId", event.getId());
        payload.put("organizerId", event.getOrganizerId());
        payload.put("title", event.getTitle());
        payload.put("startsAt", event.getStartsAt());
        payload.put("capacity", event.getCapacity());
        payload.put("status", event.getStatus().name());
        payload.put("eventFormat", event.getEventFormat().name());
        payload.put("venueName", event.getVenueName());
        payload.put("timezone", event.getTimezone());
        payload.put("registrationTypes", typeRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId()).stream()
                .map(type -> Map.of(
                        "registrationTypeId", type.getId(),
                        "name", type.getName(),
                        "capacity", type.getCapacity(),
                        "active", type.isActive()
                ))
                .toList());
        payload.put("registrationQuestions", questionRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId()).stream()
                .map(question -> Map.of(
                        "questionId", question.getId(),
                        "required", question.isRequired()
                ))
                .toList());
        return payload;
    }

    private String toJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Unable to serialize event outbox payload", ex);
        }
    }
}
