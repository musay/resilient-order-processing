package tr.net.musa.order.client.payment;

import tr.net.musa.order.client.payment.dto.ChargeRequest;
import tr.net.musa.order.client.payment.dto.ChargeResponse;
import tr.net.musa.order.client.payment.dto.RefundRequest;
import tr.net.musa.order.exception.PaymentException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * HTTP client for the external Payment Gateway, protected by a Circuit Breaker.
 *
 * <h2>Circuit Breaker: {@code payment-gateway}</h2>
 * <p>Configured in {@code application.yml}. The CB is tuned for slow-call detection:
 * it opens when >=50% of calls in the last 10 exceed 2 seconds. This is essential
 * for an external payment gateway that may become slow before failing outright.</p>
 *
 * <h2>Read Timeout</h2>
 * <p>A 3-second read timeout is set on the underlying HTTP client (see {@code RestClientConfig}).
 * If the payment gateway takes longer than 3s, the request is abandoned and
 * the circuit breaker records a slow/failed call. Combined with the CB threshold,
 * the circuit will open and protect the system from thread exhaustion.</p>
 *
 * <h2>Idempotency</h2>
 * <p>The {@code orderId} is the idempotency key. If a charge request is retried the gateway
 * returns the original {@link ChargeResponse} rather than double-charging.</p>
 */
@Component
@Slf4j
public class PaymentClient {

    private static final String CB_NAME = "payment-gateway";

    private final RestClient restClient;

    public PaymentClient(RestClient.Builder restClientBuilder,
                         PaymentGatewayProperties props) {
        this.restClient = restClientBuilder
                .baseUrl(props.url())
                .build();
    }

    /**
     * Charges the customer for the given order amount.
     *
     * @throws PaymentException if the charge fails or the circuit breaker is open.
     */
    @CircuitBreaker(name = CB_NAME, fallbackMethod = "chargeFallback")
    public ChargeResponse charge(ChargeRequest request) {
        log.info("[PaymentClient] Charging orderId={} amount={} {}",
                request.orderId(), request.amount(), request.currency());
        try {
            return restClient.post()
                    .uri("/payments/charge")
                    .body(request)
                    .retrieve()
                    .body(ChargeResponse.class);
        } catch (HttpClientErrorException ex) {
            throw new PaymentException(
                    "Payment gateway rejected charge [%s]: %s".formatted(ex.getStatusCode(), ex.getMessage()), ex);
        } catch (ResourceAccessException ex) {
            throw new PaymentException("Payment gateway unreachable (timeout or connection refused): " + ex.getMessage(), ex);
        }
    }

    /**
     * Refunds a previously successful charge.
     * Best-effort: logs failures but doesn't re-throw, allowing the saga
     * to continue marking the order as failed.
     */
    @CircuitBreaker(name = CB_NAME, fallbackMethod = "refundFallback")
    public void refund(RefundRequest request) {
        log.info("[PaymentClient] Refunding paymentId={} amount={}", request.paymentId(), request.amount());
        try {
            restClient.post()
                    .uri("/payments/refund")
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            throw new PaymentException(
                    "Refund failed for paymentId=%s: %s".formatted(request.paymentId(), ex.getMessage()), ex);
        }
    }


    @SuppressWarnings("unused")
    private ChargeResponse chargeFallback(ChargeRequest request, Throwable t) {
        log.warn("[PaymentClient] Charge fallback triggered for orderId={}: {}",
                request.orderId(), t.getMessage());
        throw new PaymentException("Payment gateway circuit breaker open for order: " + request.orderId(), t);
    }

    @SuppressWarnings("unused")
    private void refundFallback(RefundRequest request, Throwable t) {
        // Refund failure during compensation is logged as a critical alert.
        // In production: enqueue to a dead-letter topic for manual/async retry.
        log.error("[PaymentClient][CRITICAL] Refund fallback: paymentId={} amount={} COULD NOT BE REFUNDED. " +
                  "Manual intervention required. Cause: {}", request.paymentId(), request.amount(), t.getMessage());
    }
}
