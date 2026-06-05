package tr.net.musa.order.repository;

import tr.net.musa.order.domain.event.OutboxEvent;
import tr.net.musa.order.domain.event.OutboxEventStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /**
     * Fetches a batch of PENDING events for the outbox publisher to process.
     * LIMIT is applied to avoid processing the entire backlog in one poll cycle,
     * keeping memory footprint bounded.
     */
    @Query("""
            SELECT e FROM OutboxEvent e
            WHERE e.status = :status
            ORDER BY e.createdAt ASC
            LIMIT 100
            """)
    List<OutboxEvent> findTop100ByStatus(OutboxEventStatus status);
}
