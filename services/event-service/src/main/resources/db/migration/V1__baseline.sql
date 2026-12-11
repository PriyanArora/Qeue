CREATE TABLE events (
    id uuid PRIMARY KEY,
    organizer_id uuid NOT NULL,
    title varchar(120) NOT NULL,
    description text NOT NULL,
    event_format varchar(24) NOT NULL,
    category varchar(80) NOT NULL,
    banner_image_url varchar(500),
    venue_name varchar(160) NOT NULL,
    venue_city varchar(120) NOT NULL,
    venue_address varchar(240) NOT NULL,
    timezone varchar(80) NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    capacity integer NOT NULL,
    status varchar(24) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT ck_events_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_events_time_order CHECK (ends_at > starts_at),
    CONSTRAINT ck_events_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED')),
    CONSTRAINT ck_events_format CHECK (event_format IN ('IN_PERSON', 'ONLINE', 'HYBRID'))
);

CREATE INDEX idx_events_organizer_starts_at ON events (organizer_id, starts_at);
CREATE INDEX idx_events_status_starts_at ON events (status, starts_at);

CREATE TABLE registration_types (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    name varchar(120) NOT NULL,
    description text NOT NULL,
    capacity integer NOT NULL,
    active boolean NOT NULL,
    sort_order integer NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT fk_registration_types_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT ck_registration_types_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_registration_types_sort_order CHECK (sort_order >= 0)
);

CREATE INDEX idx_registration_types_event_sort ON registration_types (event_id, sort_order);

CREATE TABLE registration_questions (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    question_text varchar(500) NOT NULL,
    question_type varchar(30) NOT NULL,
    required boolean NOT NULL,
    sort_order integer NOT NULL,
    active boolean NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT fk_registration_questions_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT ck_registration_questions_type
        CHECK (question_type IN ('TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5')),
    CONSTRAINT ck_registration_questions_sort_order CHECK (sort_order >= 0)
);

CREATE INDEX idx_registration_questions_event_sort ON registration_questions (event_id, sort_order);

CREATE TABLE speakers (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    name varchar(160) NOT NULL,
    title varchar(160) NOT NULL,
    organization varchar(160) NOT NULL,
    bio text NOT NULL,
    photo_url varchar(500),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT fk_speakers_event FOREIGN KEY (event_id) REFERENCES events (id)
);

CREATE INDEX idx_speakers_event_name ON speakers (event_id, name);

CREATE TABLE sessions (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    title varchar(160) NOT NULL,
    description text NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    room_name varchar(120) NOT NULL,
    capacity integer NOT NULL,
    status varchar(30) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT fk_sessions_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT ck_sessions_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_sessions_time_order CHECK (ends_at > starts_at),
    CONSTRAINT ck_sessions_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED'))
);

CREATE INDEX idx_sessions_event_start ON sessions (event_id, starts_at);
CREATE INDEX idx_sessions_event_status_start ON sessions (event_id, status, starts_at);

-- A deleted session or speaker takes its links with it
CREATE TABLE session_speakers (
    session_id uuid NOT NULL,
    speaker_id uuid NOT NULL,
    PRIMARY KEY (session_id, speaker_id),
    CONSTRAINT fk_session_speakers_session FOREIGN KEY (session_id) REFERENCES sessions (id) ON DELETE CASCADE,
    CONSTRAINT fk_session_speakers_speaker FOREIGN KEY (speaker_id) REFERENCES speakers (id) ON DELETE CASCADE
);

CREATE INDEX idx_session_speakers_speaker ON session_speakers (speaker_id);

CREATE TABLE surveys (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL,
    title varchar(160) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT fk_surveys_event FOREIGN KEY (event_id) REFERENCES events (id)
);

CREATE INDEX idx_surveys_event_created ON surveys (event_id, created_at);

CREATE TABLE survey_questions (
    id uuid PRIMARY KEY,
    survey_id uuid NOT NULL,
    question_text varchar(500) NOT NULL,
    question_type varchar(30) NOT NULL,
    required boolean NOT NULL,
    sort_order integer NOT NULL,
    CONSTRAINT fk_survey_questions_survey FOREIGN KEY (survey_id) REFERENCES surveys (id),
    CONSTRAINT ck_survey_questions_type CHECK (question_type IN ('TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5')),
    CONSTRAINT ck_survey_questions_sort_order CHECK (sort_order >= 0)
);

CREATE INDEX idx_survey_questions_survey_sort ON survey_questions (survey_id, sort_order);

CREATE TABLE event_outbox_messages (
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
    CONSTRAINT ck_event_outbox_messages_status CHECK (status IN ('PENDING', 'PUBLISHED')),
    CONSTRAINT ck_event_outbox_messages_shape CHECK (
        (status = 'PENDING' AND payload_json IS NOT NULL AND published_at IS NULL)
        OR (status = 'PUBLISHED' AND payload_json IS NULL AND published_at IS NOT NULL)
    )
);

-- The publisher reads pending rows in seq order
CREATE INDEX idx_event_outbox_pending_seq ON event_outbox_messages (seq) WHERE status = 'PENDING';

-- The publisher deletes week-old published rows on each run
CREATE INDEX idx_event_outbox_published_at ON event_outbox_messages (published_at) WHERE status = 'PUBLISHED';
