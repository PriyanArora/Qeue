package io.github.priyanarora.qeue.eventservice.setup;

import io.github.priyanarora.qeue.eventservice.event.Event;
import io.github.priyanarora.qeue.eventservice.event.EventAccess;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Registration questions and types, editable only while the event is a draft. */
@Service
public class EventSetupService {
    private static final int MAX_REGISTRATION_TYPES = 100;
    // Every active question fits the 50 answers a registration may carry
    private static final int MAX_REGISTRATION_QUESTIONS = 50;

    private final RegistrationQuestionRepository questionRepository;
    private final RegistrationTypeRepository typeRepository;
    private final EventAccess access;

    EventSetupService(RegistrationQuestionRepository questionRepository,
                      RegistrationTypeRepository typeRepository,
                      EventAccess access) {
        this.questionRepository = questionRepository;
        this.typeRepository = typeRepository;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<RegistrationQuestionResponseDTO> listOrganizerQuestions(UUID organizerId, UUID eventId) {
        access.findOwnedEvent(organizerId, eventId);
        return questionRepository.findByEventIdOrderBySortOrderAsc(eventId)
                .stream()
                .map(SetupMapper::toQuestion)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationQuestionResponseDTO> listPublicQuestions(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return questionRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(eventId)
                .stream()
                .map(SetupMapper::toQuestion)
                .toList();
    }

    @Transactional
    public RegistrationQuestionResponseDTO createQuestion(
            UUID organizerId,
            UUID eventId,
            RegistrationQuestionRequestDTO request) {
        access.lockOwnedEvent(organizerId, eventId).requireDraft();
        Event.requireRoomForOneMore(questionRepository.countByEventId(eventId), MAX_REGISTRATION_QUESTIONS,
                "registration questions");
        RegistrationQuestion question = new RegistrationQuestion();
        question.setEventId(eventId);
        applyQuestionRequest(question, request);
        return SetupMapper.toQuestion(questionRepository.save(question));
    }

    @Transactional
    public RegistrationQuestionResponseDTO updateQuestion(
            UUID organizerId,
            UUID eventId,
            UUID questionId,
            RegistrationQuestionRequestDTO request) {
        access.lockOwnedEvent(organizerId, eventId).requireDraft();
        RegistrationQuestion question = findQuestion(eventId, questionId);
        applyQuestionRequest(question, request);
        return SetupMapper.toQuestion(question);
    }

    @Transactional(readOnly = true)
    public List<RegistrationTypeResponseDTO> listOrganizerTypes(UUID organizerId, UUID eventId) {
        access.findOwnedEvent(organizerId, eventId);
        return typeRepository.findByEventIdOrderBySortOrderAsc(eventId)
                .stream()
                .map(SetupMapper::toType)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationTypeResponseDTO> listPublicTypes(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return typeRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(eventId)
                .stream()
                .map(SetupMapper::toType)
                .toList();
    }

    @Transactional
    public RegistrationTypeResponseDTO createType(UUID organizerId, UUID eventId, RegistrationTypeRequestDTO request) {
        access.lockOwnedEvent(organizerId, eventId).requireDraft();
        Event.requireRoomForOneMore(typeRepository.countByEventId(eventId), MAX_REGISTRATION_TYPES,
                "registration types");
        RegistrationType type = new RegistrationType();
        type.setEventId(eventId);
        applyTypeRequest(type, request);
        return SetupMapper.toType(typeRepository.save(type));
    }

    @Transactional
    public RegistrationTypeResponseDTO updateType(
            UUID organizerId,
            UUID eventId,
            UUID typeId,
            RegistrationTypeRequestDTO request) {
        access.lockOwnedEvent(organizerId, eventId).requireDraft();
        RegistrationType type = findType(eventId, typeId);
        applyTypeRequest(type, request);
        return SetupMapper.toType(type);
    }

    private RegistrationQuestion findQuestion(UUID eventId, UUID questionId) {
        return questionRepository.findByIdAndEventId(questionId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration question not found"));
    }

    private RegistrationType findType(UUID eventId, UUID typeId) {
        return typeRepository.findByIdAndEventId(typeId, eventId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Registration type not found"));
    }

    private void applyQuestionRequest(RegistrationQuestion question, RegistrationQuestionRequestDTO request) {
        question.setQuestionText(request.questionText());
        question.setQuestionType(request.questionType());
        question.setRequired(request.required());
        question.setSortOrder(request.sortOrder());
        question.setActive(request.active());
    }

    private void applyTypeRequest(RegistrationType type, RegistrationTypeRequestDTO request) {
        type.setName(request.name());
        type.setDescription(request.description());
        type.setCapacity(request.capacity());
        type.setActive(request.active());
        type.setSortOrder(request.sortOrder());
    }
}
