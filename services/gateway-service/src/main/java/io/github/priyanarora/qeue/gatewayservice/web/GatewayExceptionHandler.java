package io.github.priyanarora.qeue.gatewayservice.web;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.server.mvc.common.MvcUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class GatewayExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GatewayExceptionHandler.class);
    private static final String BEARER = "Bearer";
    private static final String MISSING_TOKEN = "missing_token";

    // A request without credentials gets no error code in its challenge
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> unauthorized(HttpServletRequest request) {
        logUnauthorized(MISSING_TOKEN, request);
        return unauthorized(BEARER);
    }

    // A bad or expired bearer token names its error code, never Nimbus's description
    @ExceptionHandler(OAuth2AuthenticationException.class)
    public ResponseEntity<ProblemDetail> invalidToken(OAuth2AuthenticationException ex, HttpServletRequest request) {
        logUnauthorized(ex.getError().getErrorCode(), request);
        return unauthorized(BEARER + " error=\"" + ex.getError().getErrorCode() + "\"");
    }

    private static void logUnauthorized(String reason, HttpServletRequest request) {
        log.warn("Rejected request action=unauthorized reason={} method={} path={}", reason, request.getMethod(),
                request.getRequestURI());
    }

    // RFC 9110 requires a challenge on every 401
    private static ResponseEntity<ProblemDetail> unauthorized(String challenge) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, challenge)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Missing, invalid or expired token"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail forbidden(HttpServletRequest request) {
        // The token subject is the user id
        String userId = SecurityContextHolder.getContext().getAuthentication().getName();
        log.warn("Wrong role action=forbidden userId={} method={} path={}", userId, request.getMethod(),
                request.getRequestURI());
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Insufficient role");
    }

    // Connection refused or timed out on the way to a service
    @ExceptionHandler(ResourceAccessException.class)
    public ProblemDetail downstreamUnavailable(HttpServletRequest request) {
        log.warn("Downstream unavailable action=downstream_unavailable route={} method={} path={}",
                request.getAttribute(MvcUtils.GATEWAY_ROUTE_ID_ATTR), request.getMethod(), request.getRequestURI());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Downstream service unavailable");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected gateway-service error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error");
    }
}
