package tr.net.musa.order.client.payment.dto;

import java.math.BigDecimal;

/**
 * The compensating transaction for a successful payment charge.
 *
 * @param paymentId Original payment charge ID to refund.
 * @param amount    Amount to refund. May be partial in some business cases,
 *                  but for saga compensation we always refund the full amount.
 * @param reason    Machine-readable reason code (e.g. "ORDER_FAILED").
 */
public record RefundRequest(
        String paymentId,
        BigDecimal amount,
        String reason
) {}
