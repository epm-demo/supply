--liquibase formatted sql

--changeset supply:001-initial-schema
CREATE TABLE category (
    id          UUID         PRIMARY KEY,
    external_id VARCHAR(100) NOT NULL,
    name        VARCHAR(255) NOT NULL,
    parent_id   UUID         REFERENCES category (id),
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT uq_category_external_id UNIQUE (external_id)
);

CREATE TABLE product (
    id          UUID         PRIMARY KEY,
    external_id VARCHAR(100) NOT NULL,
    category_id UUID         NOT NULL REFERENCES category (id),
    name        VARCHAR(255) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT uq_product_external_id UNIQUE (external_id)
);

CREATE INDEX ix_product_category_id ON product (category_id);

CREATE TABLE product_unit (
    id          UUID           PRIMARY KEY,
    product_id  UUID           NOT NULL REFERENCES product (id),
    name        VARCHAR(255)   NOT NULL,
    coefficient NUMERIC(12, 3) NOT NULL,
    is_base     BOOLEAN        NOT NULL,
    created_at  TIMESTAMPTZ    NOT NULL,
    updated_at  TIMESTAMPTZ    NOT NULL,
    version     BIGINT         NOT NULL,
    CONSTRAINT uq_product_unit_name UNIQUE (product_id, name),
    CONSTRAINT ck_product_unit_coefficient_positive CHECK (coefficient > 0),
    CONSTRAINT ck_product_unit_base_coefficient CHECK (NOT is_base OR coefficient = 1)
);

CREATE UNIQUE INDEX uq_product_unit_one_base ON product_unit (product_id) WHERE is_base;

CREATE TABLE price_type (
    id          UUID         PRIMARY KEY,
    external_id VARCHAR(100) NOT NULL,
    name        VARCHAR(255) NOT NULL,
    is_default  BOOLEAN      NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT uq_price_type_external_id UNIQUE (external_id)
);

CREATE UNIQUE INDEX uq_price_type_one_default ON price_type (is_default) WHERE is_default;

CREATE TABLE product_price (
    product_id    UUID           NOT NULL REFERENCES product (id),
    price_type_id UUID           NOT NULL REFERENCES price_type (id),
    price         NUMERIC(12, 2) NOT NULL,
    CONSTRAINT pk_product_price PRIMARY KEY (product_id, price_type_id),
    CONSTRAINT ck_product_price_non_negative CHECK (price >= 0)
);

CREATE TABLE client (
    id            UUID          PRIMARY KEY,
    external_id   VARCHAR(100)  NOT NULL,
    name          VARCHAR(255)  NOT NULL,
    email         VARCHAR(255)  NOT NULL,
    address       VARCHAR(1000) NOT NULL,
    price_type_id UUID          NOT NULL REFERENCES price_type (id),
    created_at    TIMESTAMPTZ   NOT NULL,
    updated_at    TIMESTAMPTZ   NOT NULL,
    version       BIGINT        NOT NULL,
    CONSTRAINT uq_client_external_id UNIQUE (external_id),
    CONSTRAINT uq_client_email UNIQUE (email)
);

CREATE TABLE purchase_order (
    id              UUID          PRIMARY KEY,
    source_order_id VARCHAR(100)  NOT NULL,
    client_id       UUID          NOT NULL REFERENCES client (id),
    status          VARCHAR(20)   NOT NULL,
    reject_reason   VARCHAR(1000) ,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    version         BIGINT        NOT NULL,
    CONSTRAINT uq_purchase_order_source_order_id UNIQUE (source_order_id),
    CONSTRAINT ck_purchase_order_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    CONSTRAINT ck_purchase_order_reject_reason CHECK (reject_reason IS NULL OR status = 'REJECTED')
);

CREATE INDEX ix_purchase_order_status_created_at ON purchase_order (status, created_at);
CREATE INDEX ix_purchase_order_created_at ON purchase_order (created_at);

CREATE TABLE order_line (
    id          UUID           PRIMARY KEY,
    order_id    UUID           NOT NULL REFERENCES purchase_order (id),
    product_id  UUID           NOT NULL REFERENCES product (id),
    unit_name   VARCHAR(255)   NOT NULL,
    coefficient NUMERIC(12, 3) NOT NULL,
    quantity    NUMERIC(12, 3) NOT NULL,
    unit_price  NUMERIC(12, 2) NOT NULL,
    created_at  TIMESTAMPTZ    NOT NULL,
    updated_at  TIMESTAMPTZ    NOT NULL,
    version     BIGINT         NOT NULL
);

CREATE INDEX ix_order_line_order_id ON order_line (order_id);

CREATE TABLE outbox (
    id             UUID         PRIMARY KEY,
    event_type     VARCHAR(100) NOT NULL,
    payload        JSONB        NOT NULL,
    sent_at        TIMESTAMPTZ  ,
    failed_at      TIMESTAMPTZ  ,
    failure_reason VARCHAR(500) ,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    version        BIGINT       NOT NULL,
    CONSTRAINT ck_outbox_failure_reason CHECK ((failed_at IS NULL) = (failure_reason IS NULL))
);

CREATE INDEX ix_outbox_unsent ON outbox (created_at) WHERE sent_at IS NULL AND failed_at IS NULL;
