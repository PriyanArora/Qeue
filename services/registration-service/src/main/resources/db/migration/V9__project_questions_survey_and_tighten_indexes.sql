-- Active questions and survey come from EventPublished and SurveyPublished (CAP-11, CAP-12, CAP-18).
CREATE TABLE registration_question_inventory (
    question_id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    required BOOLEAN NOT NULL,
    CONSTRAINT fk_registration_question_inventory_event
        FOREIGN KEY (event_id) REFERENCES event_inventory(event_id)
);

CREATE INDEX idx_registration_question_inventory_event
    ON registration_question_inventory(event_id);

ALTER TABLE event_inventory ADD COLUMN active_survey_id UUID;

-- One CONFIRMED registration per attendee and event (CAP-5).
DROP INDEX uk_registration_active_attendee_event;
ALTER TABLE registrations DROP COLUMN active_registration_key;
CREATE UNIQUE INDEX uk_registration_confirmed_attendee_event
    ON registrations(attendee_id, event_id)
    WHERE status = 'CONFIRMED';

-- Check-in looks codes up by hash (TIX-2).
CREATE UNIQUE INDEX uk_registration_ticket_code_hash
    ON registrations(ticket_code_hash);

ALTER TABLE registrations ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
