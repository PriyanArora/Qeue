-- deleteBySpeakerId and the speaker foreign key filter on speaker_id.
CREATE INDEX idx_session_speakers_speaker ON session_speakers(speaker_id);
