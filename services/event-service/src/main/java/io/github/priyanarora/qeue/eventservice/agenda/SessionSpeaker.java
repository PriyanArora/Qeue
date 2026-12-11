package io.github.priyanarora.qeue.eventservice.agenda;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "session_speakers")
@IdClass(SessionSpeaker.Key.class)
class SessionSpeaker {
    @Id
    private UUID sessionId;

    @Id
    private UUID speakerId;

    record Key(UUID sessionId, UUID speakerId) {
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public void setSessionId(UUID sessionId) {
        this.sessionId = sessionId;
    }

    public UUID getSpeakerId() {
        return speakerId;
    }

    public void setSpeakerId(UUID speakerId) {
        this.speakerId = speakerId;
    }
}
