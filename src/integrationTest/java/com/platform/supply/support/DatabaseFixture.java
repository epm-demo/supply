package com.platform.supply.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public final class DatabaseFixture {

    private static final String TRUNCATE_ALL = """
            TRUNCATE order_line, purchase_order, product_price, product_unit, client, price_type, product, category, outbox,
                rejected_order_placement
            """;

    private final JdbcTemplate jdbc;
    private Instant lastOutboxCreatedAt = Instant.EPOCH;

    DatabaseFixture(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void truncateAll() {
        jdbc.execute(TRUNCATE_ALL);
    }

    public UUID insertPriceType(String externalId) {
        return insertPriceType(externalId, false);
    }

    public UUID insertPriceType(String externalId, boolean isDefault) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO price_type (id, external_id, name, is_default, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                """, id, externalId, "Price type " + externalId, isDefault, now, now);
        return id;
    }

    public UUID insertClient(String externalId, UUID priceTypeId) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update(
                """
                        INSERT INTO client (id, external_id, name, email, address, price_type_id, created_at, updated_at, version)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)
                        """,
                id, externalId, "Client " + externalId, externalId.toLowerCase() + "@example.com", "1 Test street",
                priceTypeId, now, now);
        return id;
    }

    public UUID insertCategory(String externalId) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO category (id, external_id, name, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, 0)
                """, id, externalId, "Category " + externalId, now, now);
        return id;
    }

    public UUID insertCategory(String externalId, UUID parentId) {
        var id = UUID.randomUUID();
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO category (id, external_id, name, parent_id, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                """, id, externalId, "Category " + externalId, parentId, now, now);
        return id;
    }

    public UUID insertProduct(String externalId) {
        var id = UUID.randomUUID();
        var categoryId = insertCategory("CAT-" + externalId);
        var now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO product (id, external_id, category_id, name, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                """, id, externalId, categoryId, "Product " + externalId, now, now);
        jdbc.update("""
                INSERT INTO product_unit (id, product_id, name, coefficient, is_base, created_at, updated_at, version)
                VALUES (?, ?, 'piece', 1, true, ?, ?, 0)
                """, UUID.randomUUID(), id, now, now);
        return id;
    }

    public UUID insertOrder(OrderRow order) {
        var id = UUID.randomUUID();
        var createdAt = Timestamp.from(order.createdAt());
        jdbc.update("""
                INSERT INTO purchase_order (id, source_order_id, client_id, status, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, 0)
                """, id, order.sourceOrderId(), order.clientId(), order.status(), createdAt, createdAt);
        jdbc.update("""
                INSERT INTO order_line (id, order_id, product_id, unit_name, coefficient, quantity, unit_price,
                    created_at, updated_at, version)
                VALUES (?, ?, ?, 'box', 12, 2, 10200.00, ?, ?, 0)
                """, UUID.randomUUID(), id, order.productId(), createdAt, createdAt);
        return id;
    }

    public UUID insertOutbox(String eventType, String envelope, OutboxState state) {
        var id = UUID.randomUUID();
        var now = nextOutboxCreatedAt();
        jdbc.update("""
                INSERT INTO outbox (id, event_type, payload, created_at, updated_at, version, sent_at, failed_at,
                    failure_reason)
                VALUES (?, ?, ?::jsonb, ?, ?, 0, ?, ?, ?)
                """,
                id, eventType, envelope, Timestamp.from(now), Timestamp.from(now),
                state == OutboxState.SENT ? Timestamp.from(now) : null,
                state == OutboxState.FAILED ? Timestamp.from(now) : null,
                state == OutboxState.FAILED ? "Rejected by SNS" : null);
        return id;
    }

    public UUID insertOutboxDueAt(String eventType, String envelope, Instant nextAttemptAt) {
        var id = insertOutbox(eventType, envelope, OutboxState.UNSENT);
        jdbc.update("UPDATE outbox SET attempts = 1, next_attempt_at = ? WHERE id = ?",
                Timestamp.from(nextAttemptAt), id);
        return id;
    }

    public OutboxDelivery outboxDelivery(UUID outboxId) {
        return jdbc.queryForObject("""
                SELECT attempts, next_attempt_at, sent_at, failed_at FROM outbox WHERE id = ?
                """, (rs, rowNum) -> new OutboxDelivery(
                rs.getInt("attempts"),
                Optional.ofNullable(rs.getTimestamp("next_attempt_at")).map(Timestamp::toInstant),
                Optional.ofNullable(rs.getTimestamp("sent_at")).map(Timestamp::toInstant),
                Optional.ofNullable(rs.getTimestamp("failed_at")).map(Timestamp::toInstant)),
                outboxId);
    }

    public List<String> rejectedOrderPlacementSourceOrderIds() {
        return jdbc.queryForList("SELECT source_order_id FROM rejected_order_placement", String.class);
    }

    private Instant nextOutboxCreatedAt() {
        var now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        lastOutboxCreatedAt = now.isAfter(lastOutboxCreatedAt) ? now : lastOutboxCreatedAt.plus(1, ChronoUnit.MICROS);
        return lastOutboxCreatedAt;
    }

    public List<OutboxRow> outboxRows() {
        return jdbc.query("""
                SELECT id, event_type, payload::text AS payload, sent_at
                FROM outbox ORDER BY created_at
                """, (rs, rowNum) -> new OutboxRow(
                rs.getObject("id", UUID.class),
                rs.getString("event_type"),
                rs.getString("payload"),
                Optional.ofNullable(rs.getTimestamp("sent_at")).map(Timestamp::toInstant)));
    }

    public List<OutboxRow> outboxRows(String eventType) {
        return outboxRows()
                .stream()
                .filter(row -> row.eventType().equals(eventType))
                .toList();
    }

    public List<String> outboxTraceparents(String eventType) {
        return jdbc.queryForList("SELECT traceparent FROM outbox WHERE event_type = ? ORDER BY created_at",
                String.class, eventType);
    }

    public String orderStatus(UUID orderId) {
        return jdbc.queryForObject("SELECT status FROM purchase_order WHERE id = ?", String.class, orderId);
    }

    public long productVersion(UUID productId) {
        return jdbc.queryForObject("SELECT version FROM product WHERE id = ?", Long.class, productId);
    }

    public int countRows(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    public enum OutboxState {
        UNSENT,
        SENT,
        FAILED
    }

    public record OrderRow(String sourceOrderId, UUID clientId, UUID productId, String status, Instant createdAt) {}

    public record OutboxDelivery(int attempts, Optional<Instant> nextAttemptAt, Optional<Instant> sentAt,
            Optional<Instant> failedAt) {}

    public record OutboxRow(UUID id, String eventType, String payload, Optional<Instant> sentAt) {}
}
