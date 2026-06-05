package tr.net.musa.order.domain.event;

/**
 * Lifecycle status of an outbox event.
 *
 * <p>The Outbox publisher transitions events from PENDING to PUBLISHED.
 * FAILED is used for events that have exceeded the maximum retry count.</p>
 */
public enum OutboxEventStatus {

    /** Newly written; awaiting publication by the background poller. */
    PENDING,

    /** Successfully published to downstream consumers. */
    PUBLISHED,

    /** Publication permanently failed after all retries. Requires manual review. */
    FAILED
}
