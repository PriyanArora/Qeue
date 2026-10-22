package com.pm.eventservice.repository;

import com.pm.eventservice.model.SessionSpeaker;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface SessionSpeakerRepository extends JpaRepository<SessionSpeaker, UUID> {
    List<SessionSpeaker> findBySessionId(UUID sessionId);

    List<SessionSpeaker> findBySessionIdIn(Collection<UUID> sessionIds);

    // Bulk delete runs at once; a derived deleteBy queues deletes after the new inserts and trips uk_session_speaker.
    @Modifying
    @Query("delete from SessionSpeaker s where s.sessionId = :sessionId")
    void deleteBySessionId(@Param("sessionId") UUID sessionId);

    @Modifying
    @Query("delete from SessionSpeaker s where s.speakerId = :speakerId")
    void deleteBySpeakerId(@Param("speakerId") UUID speakerId);
}
