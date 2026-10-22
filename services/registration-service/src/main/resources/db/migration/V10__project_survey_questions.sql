-- Survey questions come from SurveyPublished, so answers are checked like registration answers (CAP-12).
CREATE TABLE survey_question_inventory (
    question_id UUID PRIMARY KEY,
    survey_id UUID NOT NULL,
    required BOOLEAN NOT NULL,
    question_type VARCHAR(30) NOT NULL
);

CREATE INDEX idx_survey_question_inventory_survey
    ON survey_question_inventory(survey_id);
