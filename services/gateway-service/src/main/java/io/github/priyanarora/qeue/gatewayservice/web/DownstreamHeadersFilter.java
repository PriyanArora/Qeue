package io.github.priyanarora.qeue.gatewayservice.web;

import org.slf4j.MDC;
import org.springframework.cloud.gateway.server.mvc.filter.HttpHeadersFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.ServerRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import static io.github.priyanarora.qeue.gatewayservice.config.GatewayJwtProperties.EMAIL_CLAIM;
import static io.github.priyanarora.qeue.gatewayservice.config.GatewayJwtProperties.NAME_CLAIM;
import static io.github.priyanarora.qeue.gatewayservice.config.GatewayJwtProperties.ROLE_CLAIM;

// Services trust X-User-*, so client copies are dropped and only the verified token's values go downstream
@Component
class DownstreamHeadersFilter implements HttpHeadersFilter.RequestHttpHeadersFilter {
    private static final String USER_HEADER_PREFIX = "X-User-";
    private static final String USER_ID_HEADER = USER_HEADER_PREFIX + "Id";
    private static final String USER_EMAIL_HEADER = USER_HEADER_PREFIX + "Email";
    private static final String USER_NAME_HEADER = USER_HEADER_PREFIX + "Name";
    private static final String USER_ROLE_HEADER = USER_HEADER_PREFIX + "Role";

    @Override
    public HttpHeaders apply(HttpHeaders input, ServerRequest request) {
        HttpHeaders headers = new HttpHeaders();
        input.forEach((name, values) -> {
            boolean isUserHeader = name.regionMatches(true, 0, USER_HEADER_PREFIX, 0, USER_HEADER_PREFIX.length());

            if (!isUserHeader && !name.equalsIgnoreCase(HttpHeaders.AUTHORIZATION)) {
                headers.addAll(name, values);
            }
        });

        if (request.principal().orElse(null) instanceof JwtAuthenticationToken authentication) {
            Jwt jwt = authentication.getToken();
            headers.set(USER_ID_HEADER, jwt.getSubject());
            headers.set(USER_EMAIL_HEADER, jwt.getClaimAsString(EMAIL_CLAIM));
            headers.set(USER_ROLE_HEADER, jwt.getClaimAsString(ROLE_CLAIM));
            // Header values are ASCII-only, so the display name travels URL-encoded UTF-8
            headers.set(USER_NAME_HEADER, URLEncoder.encode(jwt.getClaimAsString(NAME_CLAIM), StandardCharsets.UTF_8));
        }

        headers.set(RequestIdFilter.HEADER, MDC.get(RequestIdFilter.MDC_KEY));
        return headers;
    }
}
