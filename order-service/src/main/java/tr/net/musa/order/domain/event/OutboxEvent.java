package tr.net.musa.order.domain.event;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * Outbox Event entity for Transactional Outbox pattern.
 *
 * <h2>Why this exists</h2>
 * <p>A naive implementation publishes domain events directly to a message broker
 * (e.g. Kafka) after saving to the database. This creates a window where:</p>
 * <ol>
 *   <li>The DB commit succeeds but the broker publish fails -> event lost.
 *   <li>The broker publish succeeds but the DB rolls back -> ghost event.
 * </ol>
 *
 * <p>The Transactional Outbox solves this by writing the event atomically
 * with the domain state change in the same transaction. A background {@code OutboxPublisher}
 * then polls {@code PENDING} events and publishes them by guaranteeing at-least-once delivery
 * without distributed transactions.
 *
 * <h2>Idempotency</h2>
 * <p>Consumers must be idempotent because the outbox guarantees at-least-once, not exactly-once.</p>
 */
@Entity
@Table(
        name = "outbox_events",
        indexes = @Index(name = "idx_outbox_status", columnList = "status")
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent {

    @Id
    @Column(updatable = false, nullable = false)
    private UUID id;

    @Column(name = "aggregate_id", nullable = false)
    private String aggregateId;

    @Column(name = "aggregate_type", nullable = false, length = 100)
    private String aggregateType;

    @Column(name = "event_type", nullable = false, length = 100)
    private String eventType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OutboxEventStatus status = OutboxEventStatus.PENDING;

    @Column(name = "retry_count", nullable = false)
    private int retryCount = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    public static OutboxEvent create(
            String aggregateId,
            String aggregateType,
            String eventType,
            String payload) {
        var event = new OutboxEvent();
        event.id = UUID.randomUUID();
        event.aggregateId = aggregateId;
        event.aggregateType = aggregateType;
        event.eventType = eventType;
        event.payload = payload;
        event.status = OutboxEventStatus.PENDING;
        event.createdAt = Instant.now();
        return event;
    }

    public void markPublished() {
        this.status = OutboxEventStatus.PUBLISHED;
        this.publishedAt = Instant.now();
    }

    public void incrementRetryAndFail(int maxRetries) {
        this.retryCount++;
        if (this.retryCount >= maxRetries) {
            this.status = OutboxEventStatus.FAILED;
        }
    }
}
