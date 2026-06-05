package tr.net.musa.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Payment Gateway Stub
 *
 * <p>Configurable via environment variables:</p>
 * <ul>
 *   <li>{@code APP_PAYMENT_LATENCY_MS}: artificial delay in milliseconds (default: 500).
 *   <li>{@code APP_PAYMENT_FAILURE_RATE}: random failure probability 0.0–1.0 (default: 0.0).
 * </ul>
 *
 * <p>Set {@code APP_PAYMENT_LATENCY_MS=2500} to make the payment gateway "slow"
 * (above the 2s slow-call threshold) and watch the circuit breaker open in order-service.
 */
@SpringBootApplication
public class PaymentGatewayApplication {
    static void main(String[] args) {
        SpringApplication.run(PaymentGatewayApplication.class, args);
    }
}
