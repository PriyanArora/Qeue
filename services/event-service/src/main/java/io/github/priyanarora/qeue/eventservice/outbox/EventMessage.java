package io.github.priyanarora.qeue.eventservice.outbox;

import com.fasterxml.jackson.annotation.JsonValue;

/** Each message kind event-service sends, with the eventType and routing key the AsyncAPI contract names. */
public enum EventMessage {
    EVENT_PUBLISHED("EventPublished", "event.published.v1"),
    EVENT_CANCELLED("EventCancelled", "event.cancelled.v1"),
    SURVEY_PUBLISHED("SurveyPublished", "survey.published.v1");

    private final String eventType;
    private final String routingKey;

    EventMessage(String eventType, String routingKey) {
        this.eventType = eventType;
        this.routingKey = routingKey;
    }

    @JsonValue
    public String eventType() {
        return eventType;
    }

    public String routingKey() {
        return routingKey;
    }
}
