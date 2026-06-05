package tr.net.musa.order.saga;

import java.util.UUID;

/**
 * Union representing the outcome of an Order saga execution.
 *
 * <h2>Why a sealed interface?</h2>
 * <p>A sealed interface forces every caller to handle both outcomes at compile time
 * via exhaustive switch pattern matching. This eliminates null returns, boolean flags, and unchecked casts.</p>
 *
 * <p>Example usage:</p>
 * <pre>
 * SagaResult result = orderSaga.execute(order);
 *
 * ResponseEntity<?> response = switch (result) {
 *     case SagaResult.Success s  -> ResponseEntity.ok(toResponse(s));
 *     case SagaResult.Failure f  -> ResponseEntity.status(503).body(toError(f));
 * };
 * </pre>
 */
public sealed interface SagaResult permits SagaResult.Success, SagaResult.Failure {

    /**
     * Returned when all saga steps complete successfully.
     *
     * @param orderId       The confirmed order's UUID.
     * @param reservationId The inventory reservation ID returned by inventory-service.
     * @param paymentId     The payment charge ID returned by payment-gateway.
     */
    record Success(
            UUID orderId,
            String reservationId,
            String paymentId
    ) implements SagaResult {}

    /**
     * Returned when any saga step fails, with compensation metadata.
     *
     * @param orderId     The failed order's UUID.
     * @param reason      Failure description.
     * @param stage       Which step failed
     * @param compensated Whether compensating transactions ran successfully.
     *                    If false, a compensation failure also occurred
     *                    and the system may be in a partially inconsistent state
     *                    requiring manual intervention or retry.
     */
    record Failure(
            UUID orderId,
            String reason,
            FailureStage stage,
            boolean compensated
    ) implements SagaResult {}

    enum FailureStage {
        /** Failed during inventory reservation. no compensation needed. */
        INVENTORY_RESERVATION,
        /** Failed during payment. inventory reservation was released if compensation succeeded. */
        PAYMENT_PROCESSING
    }
}
