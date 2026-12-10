-- A blank registration answer is stored as NULL (CAP-22)
ALTER TABLE registration_answers ALTER COLUMN answer_text DROP NOT NULL;

UPDATE registration_answers SET answer_text = NULL WHERE btrim(answer_text) = '';
