package com.pm.registrationservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = "qeue.ticket.secret=test-ticket-secret-with-at-least-32-bytes")
@Import(TestcontainersConfiguration.class)
class RegistrationServiceApplicationTests {

    @Test
    void contextLoads() {
    }

}
