package com.pm.eventservice.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Instant;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/** A request whose end is strictly after its start, reported under endsAt (ERR-11). */
@Constraint(validatedBy = EndsAfterStart.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface EndsAfterStart {

    String message() default "End time must be after start time";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** A request with a start and an end. */
    interface TimeRange {

        Instant startsAt();

        Instant endsAt();
    }

    /** Leaves a missing time to @NotNull. */
    class Validator implements ConstraintValidator<EndsAfterStart, TimeRange> {

        private static final String REPORTED_FIELD = "endsAt";

        @Override
        public boolean isValid(TimeRange range, ConstraintValidatorContext context) {
            if (range.startsAt() == null || range.endsAt() == null || range.endsAt().isAfter(range.startsAt())) {
                return true;
            }

            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode(REPORTED_FIELD)
                    .addConstraintViolation();
            return false;
        }
    }
}
