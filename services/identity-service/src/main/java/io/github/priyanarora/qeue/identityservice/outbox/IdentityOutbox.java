package io.github.priyanarora.qeue.identityservice.outbox;

import io.github.priyanarora.qeue.identityservice.web.RequestIdFilter;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

/** The one writer of outbox rows, run inside the caller's transaction so state and message commit together. */
@Component
public class IdentityOutbox {
    private final IdentityOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    IdentityOutbox(IdentityOutboxRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    public void verificationRequested(UUID userId, UUID tokenId, String email, String token) {
        save(userId, new AccountNotificationMessage(
                AccountMessage.ACCOUNT_VERIFICATION_REQUESTED, tokenId, email, token));
    }

    private void save(UUID aggregateId, AccountNotificationMessage payload) {
        IdentityOutboxMessage message = new IdentityOutboxMessage();
        message.setAggregateId(aggregateId);
        message.setEventType(payload.eventType().eventType());
        message.setRoutingKey(payload.eventType().routingKey());
        message.setPayloadJson(objectMapper.writeValueAsString(payload));
        message.setStatus(OutboxStatus.PENDING);
        message.setRequestId(MDC.get(RequestIdFilter.MDC_KEY));
        outboxRepository.save(message);
    }
}
