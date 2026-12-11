package io.github.priyanarora.qeue.registrationservice.config;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;

/** Holds the delivered message's request id in the log context for the whole delivery, retry or park included. */
class RequestIdAdvice implements MethodInterceptor {
    private static final String HEADER = "X-Request-ID";
    private static final String MDC_KEY = "requestId";
    // The container passes the channel first and the delivered message second
    private static final int MESSAGE_ARGUMENT = 1;

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Message message = (Message) invocation.getArguments()[MESSAGE_ARGUMENT];
        String requestId = message.getMessageProperties().getHeader(HEADER);

        if (requestId == null) {
            return invocation.proceed();
        }

        try (MDC.MDCCloseable ignored = MDC.putCloseable(MDC_KEY, requestId)) {
            return invocation.proceed();
        }
    }
}
