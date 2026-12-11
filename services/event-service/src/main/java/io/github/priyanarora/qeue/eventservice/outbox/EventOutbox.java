package io.github.priyanarora.qeue.eventservice.outbox;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationQuestionRepository;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationTypeRepository;
import io.github.priyanarora.qeue.eventservice.survey.Survey;
import io.github.priyanarora.qeue.eventservice.survey.SurveyQuestion;
import io.github.priyanarora.qeue.eventservice.survey.SurveyQuestionRepository;
import io.github.priyanarora.qeue.eventservice.survey.SurveyRepository;
import io.github.priyanarora.qeue.eventservice.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.EVENT_PUBLISHED_ROUTING_KEY;
import static io.github.priyanarora.qeue.eventservice.config.EventRabbitConfig.SURVEY_PUBLISHED_ROUTING_KEY;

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
        eventMessage(event, "EventPublished", EVENT_PUBLISHED_ROUTING_KEY);
        // Written after EventPublished so registration-service never sees a survey for an unknown event
        surveyRepository.findFirstByEventIdOrderByCreatedAtDesc(event.getId())
                .ifPresent(this::surveyPublished);
    }

    public void eventMessage(Event event, String eventType, String routingKey) {
        save(event.getId(), eventType, routingKey, toEventPayload(event, eventType));
    }

    public void surveyPublished(Survey survey) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventType", "SurveyPublished");
        payload.put("eventId", survey.getEventId());
        payload.put("surveyId", survey.getId());
        List<SurveyQuestion> questions =
                surveyQuestionRepository.findBySurveyIdInOrderBySortOrderAsc(List.of(survey.getId()));
        List<Map<String, Object>> questionPayloads = questions.stream()
                .map(question -> Map.<String, Object>of(
                        "questionId", question.getId(),
                        "required", question.isRequired(),
                        "questionType", question.getQuestionType().name()
                ))
                .toList();
        payload.put("questions", questionPayloads);
        save(survey.getEventId(), "SurveyPublished", SURVEY_PUBLISHED_ROUTING_KEY, payload);
    }

    private void save(UUID aggregateId, String eventType, String routingKey, Map<String, Object> payload) {
        EventOutboxMessage message = new EventOutboxMessage();
        message.setAggregateId(aggregateId);
        message.setEventType(eventType);
        message.setRoutingKey(routingKey);
        message.setPayloadJson(objectMapper.writeValueAsString(payload));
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
        payload.put("venueName", event.getVenueName());
        payload.put("timezone", event.getTimezone());
        List<Map<String, Object>> typePayloads = typeRepository
                .findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId())
                .stream()
                .map(type -> Map.<String, Object>of(
                        "registrationTypeId", type.getId(),
                        "name", type.getName(),
                        "capacity", type.getCapacity()
                ))
                .toList();
        List<Map<String, Object>> questionPayloads = questionRepository
                .findByEventIdAndActiveTrueOrderBySortOrderAsc(event.getId())
                .stream()
                .map(question -> Map.<String, Object>of(
                        "questionId", question.getId(),
                        "required", question.isRequired()
                ))
                .toList();
        payload.put("registrationTypes", typePayloads);
        payload.put("registrationQuestions", questionPayloads);
        return payload;
    }
}
