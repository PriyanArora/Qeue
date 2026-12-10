-- Every survey is active since V8, so the column carries nothing; the newest survey is the active one.
-- Dropping the column also drops idx_surveys_event_status_created; idx_surveys_event_created still serves the lookup.
ALTER TABLE surveys DROP COLUMN status;
