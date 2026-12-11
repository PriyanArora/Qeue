package io.github.priyanarora.qeue.registrationservice.registration;

import java.util.UUID;

record RegistrationAnswerResponseDTO(UUID questionId, String answerText) {
}
