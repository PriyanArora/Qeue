package com.pm.registrationservice.service;

import org.springframework.web.server.ResponseStatusException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** Answer rules shared by registration questions and survey questions. */
final class AnswerRules {
    private AnswerRules() {
    }

    static <T> void requireAnswersMatchQuestions(List<T> answers, Function<T, UUID> questionId, Predicate<T> isAnswered,
                                                 Map<UUID, Boolean> requiredById, String owner) {
        Set<UUID> seen = new HashSet<>();
        Set<UUID> answered = new HashSet<>();
        for (T answer : answers) {
            UUID id = questionId.apply(answer);
            if (!seen.add(id)) {
                throw new ResponseStatusException(BAD_REQUEST, "Each question can be answered only once");
            }
            if (!requiredById.containsKey(id)) {
                throw new ResponseStatusException(BAD_REQUEST, "Question does not belong to " + owner);
            }
            if (isAnswered.test(answer)) {
                answered.add(id);
            }
        }
        boolean missingRequired = requiredById.entrySet().stream()
                .anyMatch(question -> question.getValue() && !answered.contains(question.getKey()));
        if (missingRequired) {
            throw new ResponseStatusException(BAD_REQUEST, "Every required question needs an answer");
        }
    }
}
