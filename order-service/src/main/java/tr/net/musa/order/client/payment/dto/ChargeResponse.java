package tr.net.musa.order.client.payment.dto;

/**
 * Successful payment charge response.
 *
 * @param paymentId     Charge identifier. Stored on the Order and used in
 *                      refund requests during compensation.
 * @param status        Gateway specific status string (e.g. "SUCCEEDED").
 * @param maskedCard    Masked PAN for audit trail
 */
public record ChargeResponse(
        String paymentId,
        String status,
        String maskedCard
) {}
