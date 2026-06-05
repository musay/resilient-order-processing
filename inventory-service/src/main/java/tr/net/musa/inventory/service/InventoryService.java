package tr.net.musa.inventory.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory inventory service with configurable failure simulation.
 *
 * <p>Uses a {@link ConcurrentHashMap} as a fake reservation store.
 * In production this would be a proper database with optimistic locking
 * on stock levels.</p>
 *
 * <p>Set {@code app.inventory.failure-rate=0.3} to simulate 30% random failures.
 * This exercises the Circuit Breaker in the order-service.
 */
@Service
@Slf4j
public class InventoryService {

    /** Active reservations: reservationId, orderId */
    private final Map<String, String> reservations = new ConcurrentHashMap<>();

    @Value("${app.inventory.failure-rate:0.0}")
    private double failureRate;

    /**
     * Reserves inventory for the given items.
     *
     * @param orderId      Idempotency key: if already reserved, returns existing reservation.
     * @param lineItems    Products and quantities to reserve.
     * @return             A unique reservation ID.
     * @throws RuntimeException if the failure simulation triggers.
     */
    public String reserve(String orderId, Object lineItems) {
        simulateFailureIfConfigured(orderId);

        // Idempotency check: same orderId returns same reservation
        String existing = reservations.entrySet().stream()
                .filter(e -> e.getValue().equals(orderId))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);

        if (existing != null) {
            log.info("[InventoryService] Idempotent reserve. Returning existing reservationId={} for orderId={}",
                    existing, orderId);
            return existing;
        }

        String reservationId = "RES-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        reservations.put(reservationId, orderId);
        log.info("[InventoryService] Reserved reservationId={} for orderId={}", reservationId, orderId);
        return reservationId;
    }

    /**
     * Releases a reservation (compensating transaction).
     *
     * @throws IllegalArgumentException if the reservationId is not found.
     */
    public void release(String reservationId) {
        simulateFailureIfConfigured(reservationId);

        if (!reservations.containsKey(reservationId)) {
            log.warn("[InventoryService] Release requested for unknown reservationId={}. May be idempotent release",
                    reservationId);
            return; // idempotent, already released
        }
        reservations.remove(reservationId);
        log.info("[InventoryService] Released reservationId={}", reservationId);
    }

    private void simulateFailureIfConfigured(String context) {
        if (failureRate > 0 && Math.random() < failureRate) {
            log.warn("[InventoryService] Simulated failure for context={}", context);
            throw new RuntimeException("Simulated inventory failure (failureRate=" + failureRate + ")");
        }
    }
}
