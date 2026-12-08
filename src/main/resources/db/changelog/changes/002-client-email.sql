--liquibase formatted sql

--changeset supply:002-client-email
ALTER TABLE client ADD COLUMN email VARCHAR(255) NOT NULL;
ALTER TABLE client ADD CONSTRAINT uq_client_email UNIQUE (email);
