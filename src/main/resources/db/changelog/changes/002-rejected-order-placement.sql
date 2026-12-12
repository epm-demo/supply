--liquibase formatted sql

--changeset supply:002-rejected-order-placement
CREATE TABLE rejected_order_placement (
    id              UUID          PRIMARY KEY,
    source_order_id VARCHAR(100)  NOT NULL,
    client_id       UUID          NOT NULL,
    reason          VARCHAR(1000) NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    version         BIGINT        NOT NULL,
    CONSTRAINT uq_rejected_order_placement_source_order_id UNIQUE (source_order_id)
);
