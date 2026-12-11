package io.github.priyanarora.qeue.registrationservice.survey;

import java.util.UUID;

record SurveyAnswerResponseDTO(UUID questionId, String answerText, Integer ratingValue) {
}
