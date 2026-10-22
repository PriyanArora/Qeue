package com.pm.registrationservice.service;

import com.pm.registrationservice.dto.SurveyAnswerDTO;
import com.pm.registrationservice.dto.SurveySubmissionRequestDTO;
import com.pm.registrationservice.dto.SurveySubmissionResponseDTO;
import com.pm.registrationservice.model.QuestionType;
import com.pm.registrationservice.model.RegistrationStatus;
import com.pm.registrationservice.model.SurveyAnswer;
import com.pm.registrationservice.model.SurveyQuestionInventory;
import com.pm.registrationservice.model.SurveySubmission;
import com.pm.registrationservice.repository.RegistrationRepository;
import com.pm.registrationservice.repository.SurveyAnswerRepository;
import com.pm.registrationservice.repository.SurveyQuestionInventoryRepository;
import com.pm.registrationservice.repository.SurveySubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Confirmed attendees answer the event's active survey; the organizer reads the answers. */
@Service
public class SurveySubmissionService {
    private final RegistrationRepository registrationRepository;
    private final SurveyQuestionInventoryRepository surveyQuestionInventoryRepository;
    private final SurveySubmissionRepository surveySubmissionRepository;
    private final SurveyAnswerRepository surveyAnswerRepository;
    private final InventoryAccess inventoryAccess;

    public SurveySubmissionService(RegistrationRepository registrationRepository,
                                   SurveyQuestionInventoryRepository surveyQuestionInventoryRepository,
                                   SurveySubmissionRepository surveySubmissionRepository,
                                   SurveyAnswerRepository surveyAnswerRepository,
                                   InventoryAccess inventoryAccess) {
        this.registrationRepository = registrationRepository;
        this.surveyQuestionInventoryRepository = surveyQuestionInventoryRepository;
        this.surveySubmissionRepository = surveySubmissionRepository;
        this.surveyAnswerRepository = surveyAnswerRepository;
        this.inventoryAccess = inventoryAccess;
    }

    @Transactional
    public SurveySubmissionResponseDTO submitSurvey(UUID eventId,
                                                    UUID surveyId,
                                                    UUID attendeeId,
                                                    SurveySubmissionRequestDTO request) {
        registrationRepository.findFirstByEventIdAndAttendeeIdAndStatus(eventId, attendeeId, RegistrationStatus.CONFIRMED)
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "Only confirmed attendees can submit this survey"));
        if (!surveyId.equals(inventoryAccess.find(eventId).getActiveSurveyId())) {
            throw new ResponseStatusException(NOT_FOUND, "Survey not found");
        }
        if (surveySubmissionRepository.existsBySurveyIdAndAttendeeId(surveyId, attendeeId)) {
            throw new ResponseStatusException(CONFLICT, "Survey already submitted");
        }
        validateSurveyAnswers(surveyId, request.answers());
        SurveySubmission submission = new SurveySubmission();
        submission.setSurveyId(surveyId);
        submission.setEventId(eventId);
        submission.setAttendeeId(attendeeId);
        submission.setSubmittedAt(Instant.now());
        SurveySubmission saved = surveySubmissionRepository.save(submission);
        saveSurveyAnswers(saved.getId(), request.answers());
        return toResponses(List.of(saved)).getFirst();
    }

    @Transactional(readOnly = true)
    public List<SurveySubmissionResponseDTO> listSurveyResponses(UUID organizerId, UUID eventId, UUID surveyId) {
        inventoryAccess.findOwned(organizerId, eventId);
        return toResponses(surveySubmissionRepository.findByEventIdAndSurveyIdOrderBySubmittedAtDesc(eventId, surveyId));
    }

    /** Answers must match the survey's questions from SurveyPublished, plus a rating goes only to a rating question (CAP-12). */
    private void validateSurveyAnswers(UUID surveyId, List<SurveyAnswerDTO> answers) {
        Map<UUID, SurveyQuestionInventory> questions = surveyQuestionInventoryRepository.findBySurveyId(surveyId).stream()
                .collect(Collectors.toMap(SurveyQuestionInventory::getQuestionId, Function.identity()));
        Map<UUID, Boolean> requiredById = questions.values().stream()
                .collect(Collectors.toMap(SurveyQuestionInventory::getQuestionId, SurveyQuestionInventory::isRequired));
        AnswerRules.requireAnswersMatchQuestions(answers, SurveyAnswerDTO::questionId,
                answer -> answer.ratingValue() != null || StringUtils.hasText(answer.answerText()), requiredById, "this survey");
        for (SurveyAnswerDTO answer : answers) {
            boolean rating = questions.get(answer.questionId()).getQuestionType() == QuestionType.RATING_1_TO_5;
            if (rating ? StringUtils.hasText(answer.answerText()) : answer.ratingValue() != null) {
                throw new ResponseStatusException(BAD_REQUEST, "Answer does not match the question type");
            }
        }
    }

    private void saveSurveyAnswers(UUID submissionId, List<SurveyAnswerDTO> answers) {
        if (answers == null) {
            return;
        }
        for (SurveyAnswerDTO answer : answers) {
            SurveyAnswer entity = new SurveyAnswer();
            entity.setSubmissionId(submissionId);
            entity.setQuestionId(answer.questionId());
            entity.setAnswerText(answer.answerText());
            entity.setRatingValue(answer.ratingValue());
            surveyAnswerRepository.save(entity);
        }
    }

    /** Loads every submission's answers in one query, not one per row. */
    private List<SurveySubmissionResponseDTO> toResponses(List<SurveySubmission> submissions) {
        Map<UUID, List<SurveyAnswerDTO>> answers = surveyAnswerRepository
                .findBySubmissionIdIn(submissions.stream().map(SurveySubmission::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(SurveyAnswer::getSubmissionId,
                        Collectors.mapping(answer -> new SurveyAnswerDTO(answer.getQuestionId(), answer.getAnswerText(), answer.getRatingValue()),
                                Collectors.toList())));
        return submissions.stream()
                .map(submission -> new SurveySubmissionResponseDTO(
                        submission.getId(),
                        submission.getSurveyId(),
                        submission.getEventId(),
                        submission.getAttendeeId(),
                        submission.getSubmittedAt(),
                        answers.getOrDefault(submission.getId(), List.of())
                ))
                .toList();
    }
}
