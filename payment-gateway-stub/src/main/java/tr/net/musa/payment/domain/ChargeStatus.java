package tr.net.musa.payment.domain;

/**
 * Lifecycle states of a {@link Charge}.
 *
 * <ul>
 *   <li>{@code CHARGED}             — Payment authorised and captured successfully.</li>
 *   <li>{@code INSUFFICIENT_FUNDS}  — Gateway declined due to insufficient funds (HTTP 402).</li>
 *   <li>{@code FAILED}              — Unexpected gateway or processing error.</li>
 *   <li>{@code REFUNDED}            — Previously successful charge has been fully refunded.</li>
 * </ul>
 *
 * <p>Only a {@code CHARGED} record blocks idempotent retries. {@code INSUFFICIENT_FUNDS}
 * and {@code FAILED} charges may be retried with the same {@code orderId}.
 * </p>
 */
public enum ChargeStatus {
    CHARGED,
    INSUFFICIENT_FUNDS,
    FAILED,
    REFUNDED
}
