package com.pm.eventservice.service;

import com.pm.eventservice.dto.RegistrationQuestionRequestDTO;
import com.pm.eventservice.dto.RegistrationQuestionResponseDTO;
import com.pm.eventservice.dto.RegistrationTypeRequestDTO;
import com.pm.eventservice.dto.RegistrationTypeResponseDTO;
import com.pm.eventservice.mapper.EventMapper;
import com.pm.eventservice.model.RegistrationQuestion;
import com.pm.eventservice.model.RegistrationType;
import com.pm.eventservice.repository.RegistrationQuestionRepository;
import com.pm.eventservice.repository.RegistrationTypeRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/** Registration questions and types; editable only while the event is a draft (ADR 0004). */
@Service
public class EventSetupService {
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
        return questionRepository.findByEventIdOrderBySortOrderAsc(eventId).stream().map(EventMapper::toQuestion).toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationQuestionResponseDTO> listPublicQuestions(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return questionRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(eventId).stream().map(EventMapper::toQuestion).toList();
    }

    @Transactional
    public RegistrationQuestionResponseDTO createQuestion(UUID organizerId, UUID eventId, RegistrationQuestionRequestDTO request) {
        access.findEditableOwnedEvent(organizerId, eventId);
        RegistrationQuestion question = new RegistrationQuestion();
        question.setEventId(eventId);
        applyQuestionRequest(question, request);
        return EventMapper.toQuestion(questionRepository.save(question));
    }

    @Transactional
    public RegistrationQuestionResponseDTO updateQuestion(UUID organizerId, UUID eventId, UUID questionId, RegistrationQuestionRequestDTO request) {
        access.findEditableOwnedEvent(organizerId, eventId);
        RegistrationQuestion question = findQuestion(eventId, questionId);
        applyQuestionRequest(question, request);
        return EventMapper.toQuestion(question);
    }

    @Transactional
    public void deactivateQuestion(UUID organizerId, UUID eventId, UUID questionId) {
        access.findEditableOwnedEvent(organizerId, eventId);
        findQuestion(eventId, questionId).setActive(false);
    }

    @Transactional(readOnly = true)
    public List<RegistrationTypeResponseDTO> listOrganizerTypes(UUID organizerId, UUID eventId) {
        access.findOwnedEvent(organizerId, eventId);
        return typeRepository.findByEventIdOrderBySortOrderAsc(eventId).stream().map(EventMapper::toType).toList();
    }

    @Transactional(readOnly = true)
    public List<RegistrationTypeResponseDTO> listPublicTypes(UUID eventId) {
        access.requirePublishedEvent(eventId);
        return typeRepository.findByEventIdAndActiveTrueOrderBySortOrderAsc(eventId).stream().map(EventMapper::toType).toList();
    }

    @Transactional
    public RegistrationTypeResponseDTO createType(UUID organizerId, UUID eventId, RegistrationTypeRequestDTO request) {
        access.findEditableOwnedEvent(organizerId, eventId);
        RegistrationType type = new RegistrationType();
        type.setEventId(eventId);
        applyTypeRequest(type, request);
        return EventMapper.toType(typeRepository.save(type));
    }

    @Transactional
    public RegistrationTypeResponseDTO updateType(UUID organizerId, UUID eventId, UUID typeId, RegistrationTypeRequestDTO request) {
        access.findEditableOwnedEvent(organizerId, eventId);
        RegistrationType type = findType(eventId, typeId);
        applyTypeRequest(type, request);
        return EventMapper.toType(type);
    }

    @Transactional
    public void deactivateType(UUID organizerId, UUID eventId, UUID typeId) {
        access.findEditableOwnedEvent(organizerId, eventId);
        findType(eventId, typeId).setActive(false);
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
