package com.platform.supply.entities.outbox;

import com.platform.supply.entities.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "outbox")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxMessage extends BaseEntity {

    private static final int FAILURE_REASON_MAX_LENGTH = 500;
    private static final int TRACEPARENT_MAX_LENGTH = 55;

    @Column(name = "event_type", nullable = false, updatable = false)
    private String eventType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, updatable = false)
    private String payload;

    @Getter(AccessLevel.NONE)
    @Column(name = "sent_at")
    private Instant sentAt;

    @Getter(AccessLevel.NONE)
    @Column(name = "failed_at")
    private Instant failedAt;

    @Getter(AccessLevel.NONE)
    @Column(name = "failure_reason", length = FAILURE_REASON_MAX_LENGTH)
    private String failureReason;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Getter(AccessLevel.NONE)
    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "traceparent", updatable = false, length = TRACEPARENT_MAX_LENGTH)
    private String traceparent;

    public OutboxMessage(String eventType, String payload, String traceparent) {
        this.eventType = eventType;
        this.payload = payload;
        this.traceparent = traceparent;
    }

    public void markSent(Instant sentAt) {
        this.sentAt = sentAt;
    }

    public void deferRetry(Instant nextAttemptAt) {
        attempts++;
        this.nextAttemptAt = nextAttemptAt;
    }

    public void markFailed(Instant failedAt, String reason) {
        attempts++;
        this.failedAt = failedAt;
        failureReason = reason.length() > FAILURE_REASON_MAX_LENGTH
                ? reason.substring(0, FAILURE_REASON_MAX_LENGTH)
                : reason;
    }
}
