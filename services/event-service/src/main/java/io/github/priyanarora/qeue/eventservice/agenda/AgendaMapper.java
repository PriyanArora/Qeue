package io.github.priyanarora.qeue.eventservice.agenda;

import java.util.List;

/** Maps speakers and sessions to their responses. */
final class AgendaMapper {
    private AgendaMapper() {
    }

    static SpeakerResponseDTO toSpeaker(Speaker speaker) {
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

    static SessionSpeakerDTO toSessionSpeaker(Speaker speaker) {
        return new SessionSpeakerDTO(speaker.getId(), speaker.getName());
    }

    static SessionResponseDTO toSession(EventSession session, List<SessionSpeakerDTO> speakers) {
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
}
