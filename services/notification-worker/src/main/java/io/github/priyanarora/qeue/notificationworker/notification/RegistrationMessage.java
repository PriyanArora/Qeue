package io.github.priyanarora.qeue.notificationworker.notification;

import com.fasterxml.jackson.annotation.JsonValue;

/** Each message kind registration-service sends, with the eventType and routing key the AsyncAPI contract names. */
public enum RegistrationMessage {
    CONFIRMED("RegistrationConfirmed", "registration.confirmed.v1"),
    CANCELLED("RegistrationCancelled", "registration.cancelled.v1"),
    CHECK_IN_COMPLETED("CheckInCompleted", "checkin.completed.v1");

    private final String eventType;
    private final String routingKey;

    RegistrationMessage(String eventType, String routingKey) {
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
