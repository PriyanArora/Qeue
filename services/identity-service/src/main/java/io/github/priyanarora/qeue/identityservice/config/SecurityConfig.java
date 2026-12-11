package io.github.priyanarora.qeue.identityservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

// No filter chain because the gateway authenticates and forwards X-User-*
@Configuration
class SecurityConfig {
    // Writes {bcrypt} hashes and reads any prefixed hash
    // shortcut: no re-hash on login, add upgradeEncoding when the algorithm or strength changes
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
