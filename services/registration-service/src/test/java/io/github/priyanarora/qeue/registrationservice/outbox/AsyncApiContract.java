package io.github.priyanarora.qeue.registrationservice.outbox;

import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks a produced payload against its message schema in the AsyncAPI contract. */
final class AsyncApiContract {
    private static final Path CONTRACT_FILE = Path.of("../../contracts/asyncapi/event-platform-events.yaml");
    // The contract text is registered under one name, so its local refs resolve inside it
    private static final String CONTRACT = "https://qeue.test/event-platform-events.yaml";
    private static final SchemaRegistryConfig ASSERT_FORMATS =
            SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build();
    private static final SchemaRegistry SCHEMAS = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12, builder -> builder
                    .schemaRegistryConfig(ASSERT_FORMATS)
                    .schemas(Map.of(CONTRACT, readContract())));

    private AsyncApiContract() {
    }

    private static String readContract() {
        try {
            return Files.readString(CONTRACT_FILE);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    static void assertPayloadMatches(String messageName, String payloadJson) {
        Schema schema = SCHEMAS.getSchema(
                SchemaLocation.of(CONTRACT + "#/components/messages/" + messageName + "/payload"));

        assertThat(schema.validate(payloadJson, InputFormat.JSON)).as(messageName + " payload").isEmpty();
    }
}
