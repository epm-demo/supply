--liquibase formatted sql

--changeset supply:004-outbox-traceparent
ALTER TABLE outbox
    ADD COLUMN traceparent VARCHAR(55);
