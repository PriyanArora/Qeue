package io.github.priyanarora.qeue.gatewayservice.config;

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

import java.util.Set;

import static io.github.priyanarora.qeue.gatewayservice.config.GatewayJwtProperties.NAME_CLAIM;
import static io.github.priyanarora.qeue.gatewayservice.config.GatewayJwtProperties.ROLE_CLAIM;

@Configuration
class SecurityConfig {
    private static final String ORGANIZER = "ORGANIZER";
    private static final String ATTENDEE = "ATTENDEE";
    private static final Set<String> ROLES = Set.of(ORGANIZER, ATTENDEE);

    // Boot adds this to its timestamp and audience checks, issuer-uri would switch it to OIDC discovery
    @Bean
    public OAuth2TokenValidator<Jwt> tokenClaimsValidator(GatewayJwtProperties jwt) {
        return new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(jwt.issuer()),
                new JwtClaimValidator<Object>(ROLE_CLAIM, ROLES::contains),
                new JwtClaimValidator<Object>(NAME_CLAIM, name -> name instanceof String value && !value.isBlank()));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) throws Exception {
        // Security errors go through GatewayExceptionHandler so they share the ProblemDetail shape
        AuthenticationEntryPoint unauthorized =
                (request, response, ex) -> resolver.resolveException(request, response, null, ex);
        AccessDeniedHandler forbidden =
                (request, response, ex) -> resolver.resolveException(request, response, null, ex);

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(unauthorized))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/verify",
                                "/api/auth/verify/resend",
                                "/api/auth/password/forgot",
                                "/api/auth/password/reset").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/events",
                                "/api/events/{eventId}",
                                "/api/events/{eventId}/registration-questions",
                                "/api/events/{eventId}/registration-types",
                                "/api/events/{eventId}/speakers",
                                "/api/events/{eventId}/sessions",
                                "/api/events/{eventId}/surveys/active",
                                "/api/events/{eventId}/availability").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/password/change").authenticated()
                        .requestMatchers(HttpMethod.POST,
                                "/api/events/{eventId}/registrations",
                                "/api/events/{eventId}/surveys/{surveyId}/responses",
                                "/api/registrations/{registrationId}/cancel").hasRole(ATTENDEE)
                        .requestMatchers(HttpMethod.GET,
                                "/api/me/registrations",
                                "/api/me/registrations/{registrationId}/ticket",
                                "/api/me/events/{eventId}/registration").hasRole(ATTENDEE)
                        .requestMatchers(HttpMethod.GET,
                                "/api/organizer/events",
                                "/api/organizer/events/{eventId}",
                                "/api/organizer/events/{eventId}/registration-questions",
                                "/api/organizer/events/{eventId}/registration-types",
                                "/api/organizer/events/{eventId}/speakers",
                                "/api/organizer/events/{eventId}/sessions",
                                "/api/organizer/events/{eventId}/surveys",
                                "/api/organizer/events/{eventId}/registrations",
                                "/api/organizer/events/{eventId}/registrations/{registrationId}",
                                "/api/organizer/events/{eventId}/registrations/export.csv",
                                "/api/organizer/events/{eventId}/analytics",
                                "/api/organizer/events/{eventId}/surveys/{surveyId}/responses").hasRole(ORGANIZER)
                        .requestMatchers(HttpMethod.POST,
                                "/api/organizer/events",
                                "/api/organizer/events/{eventId}/publish",
                                "/api/organizer/events/{eventId}/cancel",
                                "/api/organizer/events/{eventId}/registration-questions",
                                "/api/organizer/events/{eventId}/registration-types",
                                "/api/organizer/events/{eventId}/speakers",
                                "/api/organizer/events/{eventId}/sessions",
                                "/api/organizer/events/{eventId}/surveys",
                                "/api/organizer/events/{eventId}/check-in").hasRole(ORGANIZER)
                        .requestMatchers(HttpMethod.PUT,
                                "/api/organizer/events/{eventId}",
                                "/api/organizer/events/{eventId}/registration-questions/{questionId}",
                                "/api/organizer/events/{eventId}/registration-types/{typeId}",
                                "/api/organizer/events/{eventId}/speakers/{speakerId}",
                                "/api/organizer/events/{eventId}/sessions/{sessionId}").hasRole(ORGANIZER)
                        .requestMatchers(HttpMethod.DELETE,
                                "/api/organizer/events/{eventId}/speakers/{speakerId}",
                                "/api/organizer/events/{eventId}/sessions/{sessionId}").hasRole(ORGANIZER)
                        .anyRequest().denyAll())
                .build();
    }
}
