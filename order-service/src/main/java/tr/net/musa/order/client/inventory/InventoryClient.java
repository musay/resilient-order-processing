package tr.net.musa.order.client.inventory;

import tr.net.musa.order.client.inventory.dto.ReserveInventoryRequest;
import tr.net.musa.order.client.inventory.dto.ReserveInventoryResponse;
import tr.net.musa.order.exception.InventoryUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * HTTP client for the internal Inventory Service, protected by a Circuit Breaker.
 *
 * <h2>Circuit Breaker: {@code inventory-service}</h2>
 * <p>Configured in {@code application.yml} under {@code resilience4j.circuitbreaker}.
 * The CB opens after 3 consecutive failures and stays open for 15 seconds
 * before entering HALF-OPEN to probe recovery.</p>
 *
 * <p>When the CB is open, {@link #reserveFallback} is called immediately without
 * attempting the HTTP call to prevent thread exhaustion and giving the downstream
 * service time to recover.</p>
 *
 * <h2>Idempotency</h2>
 * <p>The {@code orderId} is forwarded as the idempotency key so that retries
 * (e.g. from the outbox publisher) don't double-reserve the same inventory.
 */
@Component
@Slf4j
public class InventoryClient {

    private static final String CB_NAME = "inventory-service";

    private final RestClient restClient;

    public InventoryClient(RestClient.Builder restClientBuilder,
                           InventoryClientProperties props) {
        this.restClient = restClientBuilder
                .baseUrl(props.url())
                .build();
    }

    /**
     * Reserves inventory for an order.
     *
     * @throws InventoryUnavailableException if the service is down, rejects the request,
     *                                       or the circuit breaker is open.
     */
    @CircuitBreaker(name = CB_NAME, fallbackMethod = "reserveFallback")
    public ReserveInventoryResponse reserve(ReserveInventoryRequest request) {
        log.info("[InventoryClient] Reserving inventory for orderId={}", request.orderId());
        try {
            return restClient.post()
                    .uri("/inventory")
                    .body(request)
                    .retrieve()
                    .body(ReserveInventoryResponse.class);
        } catch (HttpClientErrorException ex) {
            // 4xx from inventory service. Treat as business-level failure (e.g., out of stock)
            throw new InventoryUnavailableException(
                    "Inventory reservation rejected [%s]: %s".formatted(ex.getStatusCode(), ex.getMessage()), ex);
        } catch (ResourceAccessException ex) {
            throw new InventoryUnavailableException("Inventory service unreachable: " + ex.getMessage(), ex);
        }
    }

    /**
     * Releases a previously created reservation
     *
     * @throws InventoryUnavailableException if the release fails. The saga logs this
     *         as a compensation failure requiring manual intervention.
     */
    @CircuitBreaker(name = CB_NAME, fallbackMethod = "releaseFallback")
    public void release(String reservationId) {
        log.info("[InventoryClient] Releasing reservation={}", reservationId);
        try {
            restClient.delete()
                    .uri("/inventory/{reservationId}", reservationId)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            throw new InventoryUnavailableException(
                    "Failed to release reservation [%s]: %s".formatted(reservationId, ex.getMessage()), ex);
        }
    }

    @SuppressWarnings("unused")
    private ReserveInventoryResponse reserveFallback(ReserveInventoryRequest request, Throwable t) {
        log.warn("[InventoryClient] Circuit open or error for orderId={}: {}", request.orderId(), t.getMessage());
        throw new InventoryUnavailableException(
                "Inventory service circuit breaker is open. Order: " + request.orderId(), t);
    }

    @SuppressWarnings("unused")
    private void releaseFallback(String reservationId, Throwable t) {
        log.error("[InventoryClient] Release fallback triggered — reservation {} may be stuck: {}",
                reservationId, t.getMessage());
        throw new InventoryUnavailableException(
                "Cannot release reservation %s — circuit open".formatted(reservationId), t);
    }
}
