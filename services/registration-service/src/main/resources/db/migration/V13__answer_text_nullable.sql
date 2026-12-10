-- A blank registration answer is stored as NULL
ALTER TABLE registration_answers ALTER COLUMN answer_text DROP NOT NULL;

UPDATE registration_answers SET answer_text = NULL WHERE answer_text ~ '^\s*$';
