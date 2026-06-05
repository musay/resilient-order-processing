package tr.net.musa.order.outbox;

import tr.net.musa.order.domain.event.OutboxEvent;
import tr.net.musa.order.domain.event.OutboxEventStatus;
import tr.net.musa.order.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Outbox Publisher
 * Polls the outbox_events table for PENDING events and publishes them to downstream consumers.
 *
 * <h2>Why polling?</h2>
 * <p>Polling is simple, reliable, and broker-agnostic. For a production system with
 * high throughput, this would be replaced by Debezium CDC (Change Data Capture), which
 * tails the Postgres WAL and pushes events to Kafka without polling latency.</p>
 *
 * <h2>Publication target</h2>
 * <p>Kafka producer, an SNS publish call or a Redis stream</p>
 *
 * <h2>Exactly-once vs At-least-once</h2>
 * <p>This poller provides at-least-once delivery. if the process crashes
 * after publishing but before marking the event as PUBLISHED, the event will be
 * re-published on the next poll. Consumers must be idempotent on the event id.
 *
 * <h2>Virtual Threads</h2>
 * <p>Spring's task scheduler uses virtual threads for @Scheduled methods, meaning this poller doesn't block
 * a platform thread during the DB round-trip.</p>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxPublisher {

    private static final int MAX_RETRIES = 5;

    private final OutboxEventRepository outboxEventRepository;

    /**
     * Polls every 5 seconds. Fixed delay ensures the next poll only
     * starts after the previous one fully completes, avoiding overlapping polls
     * under slow conditions.
     */
    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:5000}")
    @Transactional
    public void pollAndPublish() {
        List<OutboxEvent> pending = outboxEventRepository.findTop100ByStatus(OutboxEventStatus.PENDING);

        if (pending.isEmpty()) {
            return;
        }

        log.info("[OutboxPublisher] Processing {} pending event(s)", pending.size());

        for (OutboxEvent event : pending) {
            try {
                publish(event);
                event.markPublished();
            } catch (Exception ex) {
                log.error("[OutboxPublisher] Failed to publish eventId={} type={} attempt={}: {}",
                        event.getId(), event.getEventType(), event.getRetryCount() + 1, ex.getMessage());
                event.incrementRetryAndFail(MAX_RETRIES);
            }
        }

        outboxEventRepository.saveAll(pending);
    }

    /**
     * Publishes a single outbox event.
     */
    private void publish(OutboxEvent event) {
        // kafkaTemplate.send(event.getEventType(), event.getAggregateId(), event.getPayload())}
        log.info("[OutboxPublisher] PUBLISHED eventId={} type={} aggregateId={} payload={}",
                event.getId(),
                event.getEventType(),
                event.getAggregateId(),
                event.getPayload());
    }
}
