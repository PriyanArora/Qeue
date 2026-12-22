package io.github.priyanarora.qeue.registrationservice.registration;

import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** Answer rules shared by registration questions and survey questions. */
public final class AnswerRules {
    private static final int MAX_TOTAL_LENGTH = 20_000;

    private AnswerRules() {
    }

    public static <T, Q> void requireAnswersMatchQuestions(
            List<T> answers,
            Function<T, UUID> questionId,
            Function<T, String> answerText,
            Predicate<T> isAnswered,
            Map<UUID, Q> questions,
            Predicate<Q> isRequired,
            String owner) {
        int totalLength = answers.stream()
                .map(answerText)
                .filter(Objects::nonNull)
                .mapToInt(String::length)
                .sum();

        if (totalLength > MAX_TOTAL_LENGTH) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "Answers cannot exceed " + MAX_TOTAL_LENGTH + " characters in total");
        }

        Set<UUID> seen = new HashSet<>();
        Set<UUID> answered = new HashSet<>();

        for (T answer : answers) {
            UUID id = questionId.apply(answer);

            if (!seen.add(id)) {
                throw new ResponseStatusException(BAD_REQUEST, "Each question can be answered only once");
            }

            if (!questions.containsKey(id)) {
                throw new ResponseStatusException(BAD_REQUEST, "Question does not belong to " + owner);
            }

            if (isAnswered.test(answer)) {
                answered.add(id);
            }
        }

        boolean missingRequired = questions.entrySet().stream()
                .anyMatch(question -> isRequired.test(question.getValue()) && !answered.contains(question.getKey()));

        if (missingRequired) {
            throw new ResponseStatusException(BAD_REQUEST, "Every required question needs an answer");
        }
    }
}
