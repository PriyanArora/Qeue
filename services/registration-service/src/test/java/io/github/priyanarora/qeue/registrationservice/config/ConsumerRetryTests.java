package io.github.priyanarora.qeue.registrationservice.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ConsumerRetryTests {
    private static final String DELAYS_PROPERTY = "qeue.rabbitmq.retry-delays";
    private static final Duration RETRY_BUDGET = Duration.ofMinutes(15);

    @Test
    void productionRetryDelaysGrowAndCoverFifteenMinutes_OUT10() throws IOException {
        // The classpath root holds the main properties, the test values sit under config/
        String delays = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"))
                .getProperty(DELAYS_PROPERTY);
        List<Duration> parsed = Arrays.stream(delays.split(",")).map(DurationStyle::detectAndParse).toList();

        assertThat(parsed).isSortedAccordingTo(Duration::compareTo).doesNotHaveDuplicates();
        assertThat(parsed.stream().reduce(Duration.ZERO, Duration::plus)).isGreaterThanOrEqualTo(RETRY_BUDGET);
    }

    @ParameterizedTest
    @MethodSource("delaysThatDoNotGrow")
    void retryDelaysThatDoNotGrowStopStartup_OUT10(List<Duration> delays) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new ConsumerRetry("any.queue", delays, null))
                .withMessageContaining(DELAYS_PROPERTY);
    }

    static Stream<List<Duration>> delaysThatDoNotGrow() {
        return Stream.of(
                List.of(),
                List.of(Duration.ofSeconds(1), Duration.ofSeconds(1)),
                List.of(Duration.ofSeconds(2), Duration.ofSeconds(1)));
    }
}
