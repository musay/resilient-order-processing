package tr.net.musa.payment.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tr.net.musa.payment.domain.Charge;
import tr.net.musa.payment.domain.ChargeRepository;
import tr.net.musa.payment.domain.ChargeStatus;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Payment service with configurable latency and failure simulation.
 *
 * <ul>
 *   <li>{@code app.payment.latency-ms}: Adds artificial sleep before responding.
 *       Set to &gt;2000ms to trigger the slow-call threshold on the Circuit Breaker
 *       in order-service, and &gt;3000ms to trigger the read timeout.</li>
 *   <li>{@code app.payment.failure-rate}: 0.0–1.0 probability of returning 402.
 *       Set to 0.5 to make half of all charges fail. Watch the CB open after
 *       the failure-rate threshold is exceeded.</li>
 * </ul>
 *
 * <h2>Idempotency</h2>
 * <p>Charges are keyed on {@code orderId} via a unique DB constraint.
 * Only a {@code CHARGED} record blocks retries. {@code INSUFFICIENT_FUNDS} and
 * {@code FAILED} attempts may be retried with the same {@code orderId}.
 * </p>
 *
 * <h2>Audit trail</h2>
 * <p>Every charge attempt  is persisted, giving a full history of what was tried and why it failed.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private final ChargeRepository chargeRepository;

    @Value("${app.payment.latency-ms:500}")
    private long latencyMs;

    @Value("${app.payment.failure-rate:0.0}")
    private double failureRate;

    /**
     * Processes a charge, persisting every attempt (including failures) to the database.
     *
     * <p>Idempotency: re-submitting an {@code orderId} that already has a {@code CHARGED}
     * record returns the original {@code paymentId} without charging again. Failed attempts
     * ({@code INSUFFICIENT_FUNDS}, {@code FAILED}) do not block retries.
     *
     * @param orderId    Idempotency key.
     * @param customerId Customer being charged.
     * @param amount     Amount to charge.
     * @return           The payment ID of the successful charge.
     * @throws ResponseStatusException 402 on simulated decline, 500 on simulated error.
     */
    @Transactional
    public String charge(String orderId, String customerId, BigDecimal amount) {
        simulateLatency();

        // Idempotency — only a CHARGED record blocks retries
        return chargeRepository.findByOrderIdAndStatus(orderId, ChargeStatus.CHARGED)
                .map(existing -> {
                    log.info("[PaymentService] Idempotent charge — returning paymentId={} for orderId={} customerId={}",
                            existing.getPaymentId(), orderId, customerId);
                    return existing.getPaymentId();
                })
                .orElseGet(() -> processNewCharge(orderId, customerId, amount));
    }

    /**
     * Refunds a previously processed charge, updating its status to {@link ChargeStatus#REFUNDED}.
     *
     * @param paymentId The payment to refund.
     * @param amount    Amount to refund.
     */
    @Transactional
    public void refund(String paymentId, BigDecimal amount) {
        simulateLatency();

        chargeRepository.findById(paymentId).ifPresentOrElse(
                charge -> {
                    charge.setStatus(ChargeStatus.REFUNDED);
                    chargeRepository.save(charge);
                    log.info("[PaymentService] Refunded paymentId={} orderId={} customerId={} amount={}",
                            paymentId, charge.getOrderId(), charge.getCustomerId(), amount);
                },
                () -> log.warn("[PaymentService] Refund for unknown paymentId={} — may be idempotent", paymentId)
        );
    }

    private String processNewCharge(String orderId, String customerId, BigDecimal amount) {
        String paymentId = "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        if (failureRate > 0 && Math.random() < failureRate) {
            chargeRepository.save(new Charge(paymentId, orderId, customerId, ChargeStatus.INSUFFICIENT_FUNDS));
            log.warn("[PaymentService] Insufficient funds — persisted paymentId={} orderId={} amount={}",
                    paymentId, orderId, amount);
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                    "Insufficient funds (failureRate=" + failureRate + ")");
        }

        chargeRepository.save(new Charge(paymentId, orderId, customerId, ChargeStatus.CHARGED));
        log.info("[PaymentService] Charged paymentId={} orderId={} customerId={} amount={}",
                paymentId, orderId, customerId, amount);
        return paymentId;
    }

    private void simulateLatency() {
        if (latencyMs > 0) {
            log.debug("[PaymentService] Simulating {}ms latency", latencyMs);
            try {
                Thread.sleep(latencyMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
