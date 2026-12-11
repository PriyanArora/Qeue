package io.github.priyanarora.qeue.registrationservice.inventory;

import java.util.Set;
import java.util.function.Predicate;

/** Mirrors event-service's QuestionType, and an unknown value fails the message that carries it. */
public enum QuestionType {
    TEXT(answer -> true),
    LONG_TEXT(answer -> true),
    YES_NO(Set.of("YES", "NO")::contains),
    // The register form sends a rating as its digit
    RATING_1_TO_5(Set.of("1", "2", "3", "4", "5")::contains);

    private final Predicate<String> accepts;

    QuestionType(Predicate<String> accepts) {
        this.accepts = accepts;
    }

    public boolean accepts(String answerText) {
        return accepts.test(answerText);
    }
}
