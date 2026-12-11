package io.github.priyanarora.qeue.identityservice.account;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Locale;
import java.util.Set;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.nio.charset.StandardCharsets.UTF_8;

/** A password BCrypt can hash whole and that is not on the common-password list. */
@Constraint(validatedBy = PasswordPolicy.Validator.class)
@Target(FIELD)
@Retention(RUNTIME)
public @interface PasswordPolicy {
    String message() default "Password is too common";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** Leaves a missing password to @NotBlank and the length to @CodePointLength. */
    class Validator implements ConstraintValidator<PasswordPolicy, String> {
        // BCrypt reads only the first 72 bytes
        private static final int BCRYPT_MAX_BYTES = 72;
        private static final String OVER_BYTE_LIMIT = "Password must be 72 bytes or fewer";
        private static final String COMMON_PASSWORDS = "/account/common-passwords.txt";
        private static final Set<String> COMMON = loadCommonPasswords();

        @Override
        public boolean isValid(String password, ConstraintValidatorContext context) {
            if (password == null) {
                return true;
            }

            if (password.getBytes(UTF_8).length > BCRYPT_MAX_BYTES) {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate(OVER_BYTE_LIMIT).addConstraintViolation();
                return false;
            }

            return !COMMON.contains(password.toLowerCase(Locale.ROOT));
        }

        private static Set<String> loadCommonPasswords() {
            try (InputStream list = Validator.class.getResourceAsStream(COMMON_PASSWORDS)) {
                return Set.copyOf(new String(list.readAllBytes(), UTF_8).lines().toList());
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
    }
}
