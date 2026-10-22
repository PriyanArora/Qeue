package com.pm.eventservice.service;

import com.pm.eventservice.dto.SurveyQuestionRequestDTO;
import com.pm.eventservice.dto.SurveyQuestionResponseDTO;
import com.pm.eventservice.dto.SurveyRequestDTO;
import com.pm.eventservice.dto.SurveyResponseDTO;
import com.pm.eventservice.mapper.EventMapper;
import com.pm.eventservice.model.Event;
import com.pm.eventservice.model.EventStatus;
import com.pm.eventservice.model.Survey;
import com.pm.eventservice.model.SurveyQuestion;
import com.pm.eventservice.model.SurveyStatus;
import com.pm.eventservice.repository.SurveyQuestionRepository;
import com.pm.eventservice.repository.SurveyRepository;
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
public class SurveyService {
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
        return surveyRepository.findFirstByEventIdAndStatusOrderByCreatedAtDesc(eventId, SurveyStatus.ACTIVE)
                .map(survey -> toSurveyResponses(List.of(survey)).getFirst())
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Active survey not found"));
    }

    @Transactional
    public SurveyResponseDTO createSurvey(UUID organizerId, UUID eventId, SurveyRequestDTO request) {
        Event event = access.findWritableOwnedEvent(organizerId, eventId);
        Survey survey = new Survey();
        survey.setEventId(eventId);
        survey.setTitle(request.title());
        survey.setStatus(SurveyStatus.ACTIVE);
        Survey saved = surveyRepository.save(survey);
        saveSurveyQuestions(saved.getId(), request.questions());
        // A draft's survey is announced on publish instead.
        if (event.getStatus() == EventStatus.PUBLISHED) {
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
                        Collectors.mapping(EventMapper::toSurveyQuestion, Collectors.toList())));
        return surveys.stream()
                .map(survey -> EventMapper.toSurvey(survey, questionsBySurvey.getOrDefault(survey.getId(), List.of())))
                .toList();
    }
}
