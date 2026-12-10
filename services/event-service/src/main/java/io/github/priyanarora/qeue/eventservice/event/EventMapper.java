package io.github.priyanarora.qeue.eventservice.event;

import io.github.priyanarora.qeue.eventservice.agenda.EventSession;
import io.github.priyanarora.qeue.eventservice.agenda.SessionResponseDTO;
import io.github.priyanarora.qeue.eventservice.agenda.Speaker;
import io.github.priyanarora.qeue.eventservice.agenda.SpeakerResponseDTO;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationQuestion;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationQuestionResponseDTO;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationType;
import io.github.priyanarora.qeue.eventservice.setup.RegistrationTypeResponseDTO;
import io.github.priyanarora.qeue.eventservice.survey.Survey;
import io.github.priyanarora.qeue.eventservice.survey.SurveyQuestion;
import io.github.priyanarora.qeue.eventservice.survey.SurveyQuestionResponseDTO;
import io.github.priyanarora.qeue.eventservice.survey.SurveyResponseDTO;

import java.util.List;

/** The one home for entity to response mapping. */
public final class EventMapper {
    private EventMapper() {
    }

    public static EventSummaryResponseDTO toSummary(Event event) {
        return new EventSummaryResponseDTO(
                event.getId(),
                event.getTitle(),
                event.getEventFormat(),
                event.getCategory(),
                event.getBannerImageUrl(),
                event.getVenueName(),
                event.getVenueCity(),
                event.getVenueAddress(),
                event.getTimezone(),
                event.getStartsAt(),
                event.getEndsAt(),
                event.getCapacity(),
                event.getStatus()
        );
    }

    public static EventDetailResponseDTO toDetail(Event event) {
        return new EventDetailResponseDTO(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getEventFormat(),
                event.getCategory(),
                event.getBannerImageUrl(),
                event.getVenueName(),
                event.getVenueCity(),
                event.getVenueAddress(),
                event.getTimezone(),
                event.getStartsAt(),
                event.getEndsAt(),
                event.getCapacity(),
                event.getStatus(),
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }

    public static RegistrationQuestionResponseDTO toQuestion(RegistrationQuestion question) {
        return new RegistrationQuestionResponseDTO(
                question.getId(),
                question.getEventId(),
                question.getQuestionText(),
                question.getQuestionType(),
                question.isRequired(),
                question.getSortOrder(),
                question.isActive()
        );
    }

    public static RegistrationTypeResponseDTO toType(RegistrationType type) {
        return new RegistrationTypeResponseDTO(
                type.getId(),
                type.getEventId(),
                type.getName(),
                type.getDescription(),
                type.getCapacity(),
                type.isActive(),
                type.getSortOrder()
        );
    }

    public static SpeakerResponseDTO toSpeaker(Speaker speaker) {
        return new SpeakerResponseDTO(
                speaker.getId(),
                speaker.getEventId(),
                speaker.getName(),
                speaker.getTitle(),
                speaker.getOrganization(),
                speaker.getBio(),
                speaker.getPhotoUrl()
        );
    }

    public static SessionResponseDTO toSession(EventSession session, List<SpeakerResponseDTO> speakers) {
        return new SessionResponseDTO(
                session.getId(),
                session.getEventId(),
                session.getTitle(),
                session.getDescription(),
                session.getStartsAt(),
                session.getEndsAt(),
                session.getRoomName(),
                session.getCapacity(),
                session.getStatus(),
                speakers
        );
    }

    public static SurveyQuestionResponseDTO toSurveyQuestion(SurveyQuestion question) {
        return new SurveyQuestionResponseDTO(
                question.getId(),
                question.getSurveyId(),
                question.getQuestionText(),
                question.getQuestionType(),
                question.isRequired(),
                question.getSortOrder()
        );
    }

    public static SurveyResponseDTO toSurvey(Survey survey, List<SurveyQuestionResponseDTO> questions) {
        return new SurveyResponseDTO(
                survey.getId(),
                survey.getEventId(),
                survey.getTitle(),
                questions
        );
    }
}
