package io.github.priyanarora.qeue.notificationworker;

import io.github.priyanarora.qeue.notificationworker.config.NotificationRabbitConfig;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The broker users from the shipped rabbitmq.conf, with this worker's topology declared by its own user. */
@SpringBootTest(classes = NotificationRabbitConfig.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ImportAutoConfiguration(RabbitAutoConfiguration.class)
class BrokerPermissionsIntegrationTests {
    private static final int AMQP_PORT = 5672;
    private static final String PASSWORD = "broker-test-password";
    private static final String REFUSED = "ACCESS_REFUSED";
    private static final String RESET_ROUTING_KEY = "account.password-reset-requested.v1";
    private static final long TIMEOUT_MS = 5000;
    private static final GenericContainer<?> BROKER = new GenericContainer<>("rabbitmq:4.4-management-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../deploy/k8s/overlays/local/rabbitmq.conf"),
                    "/etc/rabbitmq/conf.d/20-qeue.conf")
            .withEnv("RABBITMQ_ADMIN_PASSWORD", PASSWORD)
            .withEnv("RABBITMQ_IDENTITY_PASSWORD", PASSWORD)
            .withEnv("RABBITMQ_EVENT_PASSWORD", PASSWORD)
            .withEnv("RABBITMQ_REGISTRATION_PASSWORD", PASSWORD)
            .withEnv("RABBITMQ_NOTIFICATION_PASSWORD", PASSWORD)
            .withExposedPorts(AMQP_PORT)
            .waitingFor(Wait.forLogMessage(".*Server startup complete.*", 1));

    @Autowired
    private AmqpAdmin amqpAdmin;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @DynamicPropertySource
    static void connectAsNotificationWorker(DynamicPropertyRegistry registry) {
        BROKER.start();
        registry.add("spring.rabbitmq.host", BROKER::getHost);
        registry.add("spring.rabbitmq.port", () -> BROKER.getMappedPort(AMQP_PORT));
        registry.add("spring.rabbitmq.username", () -> "qeue_notification");
        registry.add("spring.rabbitmq.password", () -> PASSWORD);
    }

    // Throws when the worker's own user may not declare or bind any part of its topology
    @BeforeEach
    void declareWorkerTopology() {
        amqpAdmin.initialize();
    }

    @Test
    void registrationUserCannotBindItsQueueToTheAccountExchange_PLT6() throws Exception {
        String queue = "registration.event-inventory";
        String accountExchange = accountExchange();

        try (Connection connection = connect("qeue_registration")) {
            Channel channel = connection.createChannel();
            channel.queueDeclare(queue, true, false, false, null);
            channel.queueBind(queue, "qeue.events", "event.published.v1");

            assertThatThrownBy(() -> channel.queueBind(queue, accountExchange, RESET_ROUTING_KEY))
                    .hasStackTraceContaining(REFUSED);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"qeue_event", "qeue_registration", "qeue_notification"})
    void onlyIdentityMayPublishToTheAccountExchange_PLT6(String user) throws Exception {
        String accountExchange = accountExchange();

        assertThatThrownBy(() -> publish(user, accountExchange, "{}")).hasStackTraceContaining(REFUSED);
    }

    @Test
    void identityMessageReachesTheAccountQueue_PLT6() throws Exception {
        publish("qeue_identity", accountExchange(), "from-identity");

        assertThat(rabbitTemplate.receiveAndConvert(NotificationRabbitConfig.ACCOUNT_QUEUE, TIMEOUT_MS))
                .isEqualTo("from-identity".getBytes(StandardCharsets.UTF_8));
    }

    // The exchange the account queue is really bound to, as the broker lists it
    private static String accountExchange() throws Exception {
        String bindings = BROKER.execInContainer(
                "rabbitmqctl", "-q", "list_bindings", "routing_key", "source_name", "destination_name").getStdout();

        return bindings.lines()
                .map(line -> line.split("\t"))
                .filter(binding -> binding[0].equals(RESET_ROUTING_KEY))
                .filter(binding -> binding[2].equals(NotificationRabbitConfig.ACCOUNT_QUEUE))
                .map(binding -> binding[1])
                .findFirst()
                .orElseThrow(() -> new AssertionError("No account binding in:\n" + bindings));
    }

    // Waits for the confirm, because the broker refuses a publish by closing the channel later
    private static void publish(String user, String exchange, String body) throws Exception {
        try (Connection connection = connect(user)) {
            Channel channel = connection.createChannel();
            channel.confirmSelect();
            channel.basicPublish(exchange, RESET_ROUTING_KEY, null, body.getBytes(StandardCharsets.UTF_8));
            channel.waitForConfirmsOrDie(TIMEOUT_MS);
        }
    }

    private static Connection connect(String user) throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(BROKER.getHost());
        factory.setPort(BROKER.getMappedPort(AMQP_PORT));
        factory.setUsername(user);
        factory.setPassword(PASSWORD);
        return factory.newConnection();
    }
}
