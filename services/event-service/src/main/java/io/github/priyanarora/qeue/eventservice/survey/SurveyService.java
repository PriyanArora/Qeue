package io.github.priyanarora.qeue.eventservice.survey;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.event.EventAccess;
import io.github.priyanarora.qeue.eventservice.outbox.EventOutbox;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Post-event surveys: organizers create them, attendees read the active one. */
@Service
class SurveyService {
    private static final int MAX_SURVEYS = 100;

    private final SurveyRepository surveyRepository;
    private final SurveyQuestionRepository surveyQuestionRepository;
    private final EventAccess access;
    private final EventOutbox outbox;

    SurveyService(SurveyRepository surveyRepository,
                  SurveyQuestionRepository surveyQuestionRepository,
                  EventAccess access,
                  EventOutbox outbox) {
        this.surveyRepository = surveyRepository;
        this.surveyQuestionRepository = surveyQuestionRepository;
        this.access = access;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public List<SurveyResponseDTO> listOrganizerSurveys(UUID organizerId, UUID eventId) {
        access.findOwnedEvent(organizerId, eventId);
        return toSurveyResponses(surveyRepository.findByEventIdOrderByCreatedAtDesc(eventId));
    }

    @Transactional(readOnly = true)
    public SurveyResponseDTO getActiveSurvey(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return surveyRepository.findFirstByEventIdOrderByCreatedAtDesc(eventId)
                .map(survey -> toSurveyResponses(List.of(survey)).getFirst())
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Active survey not found"));
    }

    @Transactional
    public SurveyResponseDTO createSurvey(UUID organizerId, UUID eventId, SurveyRequestDTO request) {
        Event event = access.lockOwnedEvent(organizerId, eventId);
        event.requireNotCancelled();
        Event.requireRoomForOneMore(surveyRepository.countByEventId(eventId), MAX_SURVEYS, "surveys");
        Survey survey = new Survey();
        survey.setEventId(eventId);
        survey.setTitle(request.title());
        Survey saved = surveyRepository.save(survey);
        saveSurveyQuestions(saved.getId(), request.questions());

        // A draft's survey is announced on publish instead.
        if (event.isPublished()) {
            outbox.surveyPublished(saved);
        }

        return toSurveyResponses(List.of(saved)).getFirst();
    }

    private void saveSurveyQuestions(UUID surveyId, List<SurveyQuestionRequestDTO> requests) {
        for (SurveyQuestionRequestDTO request : requests) {
            SurveyQuestion question = new SurveyQuestion();
            question.setSurveyId(surveyId);
            question.setQuestionText(request.questionText());
            question.setQuestionType(request.questionType());
            question.setRequired(request.required());
            question.setSortOrder(request.sortOrder());
            surveyQuestionRepository.save(question);
        }
    }

    private List<SurveyResponseDTO> toSurveyResponses(List<Survey> surveys) {
        Map<UUID, List<SurveyQuestionResponseDTO>> questionsBySurvey = surveyQuestionRepository
                .findBySurveyIdInOrderBySortOrderAsc(surveys.stream().map(Survey::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(SurveyQuestion::getSurveyId,
                        Collectors.mapping(SurveyMapper::toSurveyQuestion, Collectors.toList())));
        return surveys.stream()
                .map(survey -> SurveyMapper.toSurvey(survey, questionsBySurvey.getOrDefault(survey.getId(), List.of())))
                .toList();
    }
}
