package com.pm.gatewayservice.config;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration
public class SecurityConfig {
    // Boot adds this to its timestamp and audience checks, issuer-uri would switch it to OIDC discovery
    @Bean
    public OAuth2TokenValidator<Jwt> tokenClaimsValidator(GatewayJwtProperties jwt) {
        return new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(jwt.issuer()),
                new JwtClaimValidator<Object>("role", role -> "ORGANIZER".equals(role) || "ATTENDEE".equals(role)),
                new JwtClaimValidator<Object>("name", name -> name instanceof String value && !value.isBlank()));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        // Security errors go through GatewayExceptionHandler so they share the ProblemDetail shape.
        AuthenticationEntryPoint unauthorized = (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        AccessDeniedHandler forbidden = (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()).authenticationEntryPoint(unauthorized))
                .exceptionHandling(exception -> exception.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        .requestMatchers(
                                "/api/events/*/registrations",
                                "/api/events/*/surveys/*/responses",
                                "/api/registrations/**",
                                "/api/me/registrations/**").hasRole("ATTENDEE")
                        .requestMatchers(HttpMethod.GET, "/api/events/**").permitAll()
                        .requestMatchers("/api/organizer/events/**").hasRole("ORGANIZER")
                        .anyRequest().authenticated())
                .build();
    }
}
