package io.github.priyanarora.qeue.registrationservice.web;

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

/** Builds a {@link CurrentUser} from the headers the gateway sets; any missing or malformed header gives 401. */
@Component
public class CurrentUserResolver implements HandlerMethodArgumentResolver, WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(this);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == CurrentUser.class;
    }

    @Override
    public CurrentUser resolveArgument(MethodParameter parameter,
                                       ModelAndViewContainer mavContainer,
                                       NativeWebRequest request,
                                       WebDataBinderFactory binderFactory) {
        String id = request.getHeader("X-User-Id");
        String email = request.getHeader("X-User-Email");
        String name = request.getHeader("X-User-Name");
        String role = request.getHeader("X-User-Role");
        if (!StringUtils.hasText(id) || !StringUtils.hasText(email) || !StringUtils.hasText(name) || !StringUtils.hasText(role)) {
            throw new ResponseStatusException(UNAUTHORIZED, "Sign-in is required");
        }
        try {
            // The gateway URL-encodes the name, and an unknown role fails like a bad id
            return new CurrentUser(UUID.fromString(id), email, URLDecoder.decode(name, StandardCharsets.UTF_8), CurrentUser.Role.valueOf(role));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(UNAUTHORIZED, "Sign-in is required");
        }
    }
}
