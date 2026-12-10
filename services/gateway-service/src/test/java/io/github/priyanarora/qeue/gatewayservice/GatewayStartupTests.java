package io.github.priyanarora.qeue.gatewayservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayStartupTests {
    @Test
    void gatewayRefusesToStartWithoutPublicKey_AUTH3() {
        // Boot's public-key decoder is the bean that cannot be built without the key
        SpringApplicationBuilder gateway = new SpringApplicationBuilder(GatewayServiceApplication.class);

        assertThatThrownBy(() -> gateway.run("--server.port=0", "--IDENTITY_JWT_PUBLIC_KEY="))
                .hasMessageContaining("Error creating bean with name 'jwtDecoderByPublicKeyValue'");
    }
}
