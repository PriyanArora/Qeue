package io.github.priyanarora.qeue.eventservice.agenda;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface SpeakerRepository extends JpaRepository<Speaker, UUID> {
    List<Speaker> findByEventIdOrderByNameAsc(UUID eventId);

    @Query("""
            select speaker from Speaker speaker
            where speaker.eventId = :eventId and exists (
                select 1 from SessionSpeaker link, EventSession session
                where link.speakerId = speaker.id and session.id = link.sessionId
                and session.status = io.github.priyanarora.qeue.eventservice.agenda.SessionStatus.PUBLISHED)
            order by speaker.name
            """)
    List<Speaker> findPublicSpeakers(@Param("eventId") UUID eventId);

    long countByEventId(UUID eventId);

    Optional<Speaker> findByIdAndEventId(UUID id, UUID eventId);
}
