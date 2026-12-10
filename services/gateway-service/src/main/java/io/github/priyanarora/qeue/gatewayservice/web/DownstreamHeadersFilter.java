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

// Services trust X-User-*, so client copies are dropped and only the verified token's values go downstream (AUTH-7, AUTH-8).
@Component
public class DownstreamHeadersFilter implements HttpHeadersFilter.RequestHttpHeadersFilter {
    @Override
    public HttpHeaders apply(HttpHeaders input, ServerRequest request) {
        HttpHeaders headers = new HttpHeaders();
        input.forEach((name, values) -> {
            if (!name.regionMatches(true, 0, "X-User-", 0, 7) && !name.equalsIgnoreCase(HttpHeaders.AUTHORIZATION)) {
                headers.addAll(name, values);
            }
        });
        if (request.principal().orElse(null) instanceof JwtAuthenticationToken authentication) {
            Jwt jwt = authentication.getToken();
            headers.set("X-User-Id", jwt.getSubject());
            headers.set("X-User-Email", jwt.getClaimAsString("email"));
            headers.set("X-User-Role", jwt.getClaimAsString("role"));
            // Header values are ASCII-only, so the display name travels URL-encoded UTF-8.
            headers.set("X-User-Name", URLEncoder.encode(jwt.getClaimAsString("name"), StandardCharsets.UTF_8));
        }
        headers.set(RequestIdFilter.HEADER, MDC.get(RequestIdFilter.MDC_KEY));
        return headers;
    }
}
