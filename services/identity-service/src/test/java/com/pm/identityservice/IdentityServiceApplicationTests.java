package com.pm.identityservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "identity.jwt.secret=test-identity-secret-minimum-32-characters",
        "identity.jwt.issuer=qeue-identity",
        "identity.jwt.expiration-minutes=60"
})
@Import(TestcontainersConfiguration.class)
class IdentityServiceApplicationTests {
    @Test
    void contextLoads() {
    }
}
