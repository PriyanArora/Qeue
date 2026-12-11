package io.github.priyanarora.qeue.notificationworker.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConsumerRetryTests {
    private static final Duration RETRY_BUDGET = Duration.ofMinutes(15);

    @Test
    void productionRetryDelaysGrowAndCoverFifteenMinutes_OUT10() throws IOException {
        // The classpath root holds the main properties, the test values sit under config/
        String delays = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"))
                .getProperty(ConsumerRetry.DELAYS_PROPERTY);
        List<Duration> parsed = Arrays.stream(delays.split(",")).map(DurationStyle::detectAndParse).toList();

        assertThat(parsed).isSortedAccordingTo(Duration::compareTo).doesNotHaveDuplicates();
        assertThat(parsed.stream().reduce(Duration.ZERO, Duration::plus)).isGreaterThanOrEqualTo(RETRY_BUDGET);
    }
}
