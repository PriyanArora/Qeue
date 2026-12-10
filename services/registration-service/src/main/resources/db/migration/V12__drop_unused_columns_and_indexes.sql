-- The ticket's issuedAt is registrations.created_at; the other three indexes serve no query.
ALTER TABLE registrations DROP COLUMN ticket_code_issued_at;
DROP INDEX idx_registration_answers_registration;
DROP INDEX idx_survey_answers_submission;
DROP INDEX idx_event_inventory_status;
