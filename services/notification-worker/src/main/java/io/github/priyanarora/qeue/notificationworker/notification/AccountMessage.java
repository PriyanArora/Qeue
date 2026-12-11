package io.github.priyanarora.qeue.notificationworker.notification;

import com.fasterxml.jackson.annotation.JsonValue;

/** Each message kind identity-service sends, with the eventType and routing key the AsyncAPI contract names. */
public enum AccountMessage {
    ACCOUNT_VERIFICATION_REQUESTED("AccountVerificationRequested", "account.verification-requested.v1"),
    PASSWORD_RESET_REQUESTED("PasswordResetRequested", "account.password-reset-requested.v1");

    private final String eventType;
    private final String routingKey;

    AccountMessage(String eventType, String routingKey) {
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
