package io.github.priyanarora.qeue.registrationservice.survey;

import io.github.priyanarora.qeue.registrationservice.inventory.InventoryAccess;
import io.github.priyanarora.qeue.registrationservice.inventory.QuestionType;
import io.github.priyanarora.qeue.registrationservice.inventory.SurveyQuestionInventory;
import io.github.priyanarora.qeue.registrationservice.inventory.SurveyQuestionInventoryRepository;
import io.github.priyanarora.qeue.registrationservice.registration.AnswerRules;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationRepository;
import io.github.priyanarora.qeue.registrationservice.registration.RegistrationStatus;
import io.github.priyanarora.qeue.registrationservice.web.Paging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Confirmed attendees answer the event's active survey, and the organizer reads the answers. */
@Service
class SurveySubmissionService {
    private static final Logger log = LoggerFactory.getLogger(SurveySubmissionService.class);
    private static final Set<String> YES_NO_ANSWERS = Set.of("YES", "NO");
    // The id breaks ties so no row repeats or drops between pages
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "submittedAt", "id");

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
        if (!registrationRepository.existsByEventIdAndAttendeeIdAndStatus(eventId, attendeeId,
                RegistrationStatus.CONFIRMED)) {
            log.warn("Survey from an attendee without a confirmed registration action=forbidden userId={} eventId={}",
                    attendeeId, eventId);
            throw new ResponseStatusException(FORBIDDEN, "Only confirmed attendees can submit this survey");
        }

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
    public Page<SurveySubmissionResponseDTO> listSurveyResponses(UUID organizerId, UUID eventId, UUID surveyId,
                                                                 Pageable page) {
        inventoryAccess.findOwned(organizerId, eventId);

        // A survey's questions arrive with SurveyPublished, so an id with none was never published
        if (!surveyQuestionInventoryRepository.existsBySurveyId(surveyId)) {
            throw new ResponseStatusException(NOT_FOUND, "Survey not found");
        }

        Pageable newestFirst = Paging.fixedOrder(page, NEWEST_FIRST);
        Page<SurveySubmission> submissions =
                surveySubmissionRepository.findByEventIdAndSurveyId(eventId, surveyId, newestFirst);
        return new PageImpl<>(toResponses(submissions.getContent()), newestFirst, submissions.getTotalElements());
    }

    /** Answers must match the survey's SurveyPublished questions, and a rating goes only to a rating question. */
    private void validateSurveyAnswers(UUID surveyId, List<SurveyAnswerDTO> answers) {
        Map<UUID, SurveyQuestionInventory> questions = surveyQuestionInventoryRepository.findBySurveyId(surveyId)
                .stream()
                .collect(Collectors.toMap(SurveyQuestionInventory::getQuestionId, Function.identity()));
        AnswerRules.requireAnswersMatchQuestions(
                answers,
                SurveyAnswerDTO::questionId,
                SurveyAnswerDTO::answerText,
                answer -> answer.ratingValue() != null || StringUtils.hasText(answer.answerText()),
                questions,
                SurveyQuestionInventory::isRequired,
                "this survey");

        for (SurveyAnswerDTO answer : answers) {
            if (!fitsQuestionType(questions.get(answer.questionId()).getQuestionType(), answer)) {
                throw new ResponseStatusException(BAD_REQUEST, "Answer does not match the question type");
            }
        }
    }

    // A rating goes only to a rating question, and a yes-no answer is exactly YES or NO
    private static boolean fitsQuestionType(QuestionType type, SurveyAnswerDTO answer) {
        boolean hasText = StringUtils.hasText(answer.answerText());
        boolean hasRating = answer.ratingValue() != null;
        return switch (type) {
            case RATING_1_TO_5 -> !hasText;
            case YES_NO -> !hasRating && (!hasText || YES_NO_ANSWERS.contains(answer.answerText()));
            case TEXT, LONG_TEXT -> !hasRating;
        };
    }

    private void saveSurveyAnswers(UUID submissionId, List<SurveyAnswerDTO> answers) {
        List<SurveyAnswer> entities = answers.stream()
                .map(answer -> {
                    SurveyAnswer entity = new SurveyAnswer();
                    entity.setSubmissionId(submissionId);
                    entity.setQuestionId(answer.questionId());
                    entity.setAnswerText(answer.answerText());
                    entity.setRatingValue(answer.ratingValue());
                    return entity;
                })
                .toList();
        surveyAnswerRepository.saveAll(entities);
    }

    /** Loads every submission's answers in one query, not one per row. */
    private List<SurveySubmissionResponseDTO> toResponses(List<SurveySubmission> submissions) {
        Map<UUID, List<SurveyAnswerResponseDTO>> answers = surveyAnswerRepository
                .findBySubmissionIdIn(submissions.stream().map(SurveySubmission::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(SurveyAnswer::getSubmissionId,
                        Collectors.mapping(SurveyMapper::toAnswer, Collectors.toList())));
        return submissions.stream()
                .map(submission -> SurveyMapper.toResponse(
                        submission,
                        answers.getOrDefault(submission.getId(), List.of())))
                .toList();
    }
}
