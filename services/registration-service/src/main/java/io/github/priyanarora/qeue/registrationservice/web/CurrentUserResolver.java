package io.github.priyanarora.qeue.registrationservice.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.UNAUTHORIZED;

/** Builds a {@link CurrentUser} from the headers the gateway sets, and any missing or malformed header gives 401. */
@Component
class CurrentUserResolver implements HandlerMethodArgumentResolver, WebMvcConfigurer {
    private static final Logger log = LoggerFactory.getLogger(CurrentUserResolver.class);
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_EMAIL_HEADER = "X-User-Email";
    private static final String USER_NAME_HEADER = "X-User-Name";
    private static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String SIGN_IN_REQUIRED = "Sign-in is required";

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(this);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == CurrentUser.class;
    }

    @Override
    public CurrentUser resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        String id = request.getHeader(USER_ID_HEADER);
        String email = request.getHeader(USER_EMAIL_HEADER);
        String name = request.getHeader(USER_NAME_HEADER);
        String role = request.getHeader(USER_ROLE_HEADER);
        boolean anyHeaderMissing = !StringUtils.hasText(id)
                || !StringUtils.hasText(email)
                || !StringUtils.hasText(name)
                || !StringUtils.hasText(role);

        if (anyHeaderMissing) {
            log.warn("Missing user headers action=unauthorized reason=missing_user_headers");
            throw new ResponseStatusException(UNAUTHORIZED, SIGN_IN_REQUIRED);
        }

        try {
            // The gateway URL-encodes the name, and an unknown role fails like a bad id
            String decodedName = URLDecoder.decode(name, StandardCharsets.UTF_8);
            return new CurrentUser(UUID.fromString(id), email, decodedName, CurrentUser.Role.valueOf(role));
        } catch (IllegalArgumentException ex) {
            log.warn("Malformed user headers action=unauthorized reason=malformed_user_headers");
            throw new ResponseStatusException(UNAUTHORIZED, SIGN_IN_REQUIRED);
        }
    }
}
