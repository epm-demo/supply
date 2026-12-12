--liquibase formatted sql

--changeset supply:003-outbox-retry
ALTER TABLE outbox
    ADD COLUMN attempts        INTEGER     NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ;

ALTER TABLE outbox ADD CONSTRAINT ck_outbox_attempts_non_negative CHECK (attempts >= 0);
