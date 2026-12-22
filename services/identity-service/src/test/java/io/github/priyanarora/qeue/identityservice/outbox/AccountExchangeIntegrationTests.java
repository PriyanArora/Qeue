package io.github.priyanarora.qeue.identityservice.outbox;

import io.github.priyanarora.qeue.identityservice.RabbitTestcontainersConfiguration;
import io.github.priyanarora.qeue.identityservice.TestcontainersConfiguration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import({TestcontainersConfiguration.class, RabbitTestcontainersConfiguration.class})
class AccountExchangeIntegrationTests {
    private static final TopicExchange ACCOUNT_EXCHANGE = new TopicExchange("qeue.accounts");
    private static final long RECEIVE_TIMEOUT_MS = 5000;

    @Autowired
    private IdentityOutbox outbox;

    @Autowired
    private IdentityOutboxPublisher outboxPublisher;

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Rows left by other tests would hold back the one sent here
    @BeforeEach
    void emptyOutbox() {
        jdbcTemplate.update("TRUNCATE identity_outbox_messages");
    }

    @Test
    void accountMessagesGoToTheAccountExchange_OUT5() {
        Queue queue = amqpAdmin.declareQueue();
        amqpAdmin.declareExchange(ACCOUNT_EXCHANGE);
        amqpAdmin.declareBinding(BindingBuilder.bind(queue).to(ACCOUNT_EXCHANGE)
                .with("account.password-reset-requested.v1"));
        transactionTemplate.executeWithoutResult(status -> outbox.tokenIssued(AccountMessage.PASSWORD_RESET_REQUESTED,
                UUID.randomUUID(), UUID.randomUUID(), "new-user@example.com", "c29tZS1yYW5kb20tdG9rZW4"));

        outboxPublisher.publishPending();

        assertThat(rabbitTemplate.receive(queue.getName(), RECEIVE_TIMEOUT_MS)).isNotNull();
    }
}
