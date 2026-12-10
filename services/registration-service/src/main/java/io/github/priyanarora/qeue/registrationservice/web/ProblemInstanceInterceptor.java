package io.github.priyanarora.qeue.registrationservice.web;

import org.springframework.http.HttpRequest;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.net.URI;
import java.util.List;

/** Sets every error body's instance to the request path, which Spring stopped doing in Framework 7.1. */
@Component
public class ProblemInstanceInterceptor implements ErrorResponse.Interceptor, WebMvcConfigurer {

    @Override
    public void addErrorResponseInterceptors(List<ErrorResponse.Interceptor> interceptors) {
        interceptors.add(this);
    }

    @Override
    public void handleError(ProblemDetail problem, ErrorResponse errorResponse) {
        // Spring MVC always calls the overload below, which carries the request.
    }

    @Override
    public void handleError(ProblemDetail problem, ErrorResponse errorResponse, HttpRequest request) {
        if (problem.getInstance() == null) {
            problem.setInstance(URI.create(request.getURI().getRawPath()));
        }
    }
}
