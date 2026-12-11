CREATE TABLE event_inventory (
    event_id uuid PRIMARY KEY,
    organizer_id uuid NOT NULL,
    title varchar(255) NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    venue_name varchar(160) NOT NULL,
    timezone varchar(80) NOT NULL,
    capacity integer NOT NULL,
    confirmed_count integer NOT NULL,
    event_status varchar(30) NOT NULL,
    active_survey_id uuid,
    CONSTRAINT ck_event_inventory_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_event_inventory_confirmed_count CHECK (confirmed_count BETWEEN 0 AND capacity),
    CONSTRAINT ck_event_inventory_status CHECK (event_status IN ('PUBLISHED', 'CANCELLED')),
    CONSTRAINT ck_event_inventory_time_order CHECK (ends_at > starts_at)
);

CREATE TABLE registration_type_inventory (
    registration_type_id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    name varchar(120) NOT NULL,
    capacity integer NOT NULL,
    confirmed_count integer NOT NULL,
    active boolean NOT NULL,
    CONSTRAINT fk_registration_type_inventory_event FOREIGN KEY (event_id) REFERENCES event_inventory (event_id),
    CONSTRAINT ck_registration_type_inventory_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_registration_type_inventory_confirmed_count CHECK (confirmed_count BETWEEN 0 AND capacity)
);

CREATE INDEX idx_registration_type_inventory_event ON registration_type_inventory (event_id);

CREATE TABLE registration_question_inventory (
    question_id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    required boolean NOT NULL,
    question_type varchar(30) NOT NULL,
    CONSTRAINT ck_registration_question_inventory_type
        CHECK (question_type IN ('TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5')),
    CONSTRAINT fk_registration_question_inventory_event FOREIGN KEY (event_id) REFERENCES event_inventory (event_id)
);

CREATE INDEX idx_registration_question_inventory_event ON registration_question_inventory (event_id);

CREATE TABLE survey_question_inventory (
    question_id uuid PRIMARY KEY,
    survey_id uuid NOT NULL,
    required boolean NOT NULL,
    question_type varchar(30) NOT NULL,
    CONSTRAINT ck_survey_question_inventory_type
        CHECK (question_type IN ('TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5'))
);

CREATE INDEX idx_survey_question_inventory_survey ON survey_question_inventory (survey_id);

CREATE TABLE registrations (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    attendee_id uuid NOT NULL,
    attendee_email varchar(320) NOT NULL,
    attendee_display_name_snapshot varchar(160) NOT NULL,
    registration_type_id uuid,
    registration_type_name_snapshot varchar(120),
    status varchar(30) NOT NULL,
    check_in_status varchar(30) NOT NULL,
    checked_in_at timestamptz,
    ticket_code_hash varchar(128) NOT NULL,
    idempotency_key varchar(120) NOT NULL,
    created_at timestamptz NOT NULL,
    cancelled_at timestamptz,
    CONSTRAINT fk_registrations_event_inventory FOREIGN KEY (event_id) REFERENCES event_inventory (event_id),
    CONSTRAINT fk_registrations_type FOREIGN KEY (registration_type_id)
        REFERENCES registration_type_inventory (registration_type_id),
    CONSTRAINT uk_registration_attendee_idempotency UNIQUE (attendee_id, idempotency_key),
    CONSTRAINT uk_registration_ticket_code_hash UNIQUE (ticket_code_hash),
    CONSTRAINT ck_registrations_status CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    CONSTRAINT ck_registrations_check_in_status CHECK (check_in_status IN ('NOT_CHECKED_IN', 'CHECKED_IN'))
);

-- One confirmed registration per attendee and event, and a cancelled one frees the slot
CREATE UNIQUE INDEX uk_registration_confirmed_attendee_event ON registrations (attendee_id, event_id)
    WHERE status = 'CONFIRMED';
CREATE INDEX idx_registrations_attendee_created ON registrations (attendee_id, created_at);
CREATE INDEX idx_registrations_event_status ON registrations (event_id, status);

CREATE TABLE registration_answers (
    id uuid PRIMARY KEY,
    registration_id uuid NOT NULL,
    question_id uuid NOT NULL,
    answer_text text,
    created_at timestamptz NOT NULL,
    CONSTRAINT fk_registration_answers_registration FOREIGN KEY (registration_id) REFERENCES registrations (id),
    CONSTRAINT uk_registration_answer_question UNIQUE (registration_id, question_id)
);

CREATE TABLE survey_submissions (
    id uuid PRIMARY KEY,
    survey_id uuid NOT NULL,
    event_id uuid NOT NULL,
    attendee_id uuid NOT NULL,
    submitted_at timestamptz NOT NULL,
    CONSTRAINT fk_survey_submissions_event FOREIGN KEY (event_id) REFERENCES event_inventory (event_id),
    CONSTRAINT uk_survey_submission_attendee UNIQUE (survey_id, attendee_id)
);

CREATE INDEX idx_survey_submissions_event ON survey_submissions (event_id);

CREATE TABLE survey_answers (
    id uuid PRIMARY KEY,
    submission_id uuid NOT NULL,
    question_id uuid NOT NULL,
    answer_text text,
    rating_value integer,
    CONSTRAINT fk_survey_answers_submission FOREIGN KEY (submission_id) REFERENCES survey_submissions (id),
    CONSTRAINT uk_survey_answer_question UNIQUE (submission_id, question_id),
    CONSTRAINT ck_survey_answers_rating CHECK (rating_value BETWEEN 1 AND 5),
    CONSTRAINT ck_survey_answers_one_value CHECK (answer_text IS NULL OR rating_value IS NULL)
);

CREATE TABLE registration_outbox_messages (
    id uuid PRIMARY KEY,
    seq bigint GENERATED ALWAYS AS IDENTITY,
    aggregate_id uuid NOT NULL,
    event_type varchar(120) NOT NULL,
    routing_key varchar(120) NOT NULL,
    -- A sent row keeps no payload, so PII and tokens never outlive the send
    payload_json text,
    status varchar(30) NOT NULL,
    created_at timestamptz NOT NULL,
    published_at timestamptz,
    request_id varchar(64),
    CONSTRAINT ck_registration_outbox_messages_status CHECK (status IN ('PENDING', 'PUBLISHED')),
    CONSTRAINT ck_registration_outbox_messages_shape CHECK (
        (status = 'PENDING' AND payload_json IS NOT NULL AND published_at IS NULL)
        OR (status = 'PUBLISHED' AND payload_json IS NULL AND published_at IS NOT NULL)
    )
);

-- The publisher reads pending rows in seq order
CREATE INDEX idx_registration_outbox_pending_seq ON registration_outbox_messages (seq) WHERE status = 'PENDING';

-- The publisher deletes week-old published rows on each run
CREATE INDEX idx_registration_outbox_published_at ON registration_outbox_messages (published_at) WHERE status = 'PUBLISHED';
