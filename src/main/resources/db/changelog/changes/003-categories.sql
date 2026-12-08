--liquibase formatted sql

--changeset supply:003-categories
CREATE TABLE category (
    id          UUID         PRIMARY KEY,
    external_id VARCHAR(100) NOT NULL,
    name        VARCHAR(255) NOT NULL,
    parent_id   UUID         REFERENCES category (id),
    CONSTRAINT uq_category_external_id UNIQUE (external_id)
);

ALTER TABLE product ADD COLUMN category_id UUID NOT NULL REFERENCES category (id);

CREATE INDEX ix_product_category_id ON product (category_id);
