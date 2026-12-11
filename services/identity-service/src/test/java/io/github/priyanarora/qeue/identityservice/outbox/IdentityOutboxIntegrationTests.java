package io.github.priyanarora.qeue.identityservice.outbox;

import io.github.priyanarora.qeue.identityservice.IdentityIntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

class IdentityOutboxIntegrationTests extends IdentityIntegrationTest {
    @Autowired
    private IdentityOutbox outbox;

    @Autowired
    private IdentityOutboxRepository outboxRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void accountVerificationPayloadMatchesAsyncApi_OUT14() {
        UUID userId = UUID.randomUUID();

        transactionTemplate.executeWithoutResult(status -> outbox.verificationRequested(
                userId, UUID.randomUUID(), "new-user@example.com", "c29tZS1yYW5kb20tdG9rZW4"));

        IdentityOutboxMessage row = outboxRepository.findAll().stream()
                .filter(message -> message.getAggregateId().equals(userId))
                .findFirst()
                .orElseThrow();
        AsyncApiContract.assertPayloadMatches("AccountVerificationRequested", row.getPayloadJson());
    }
}
