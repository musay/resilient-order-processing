package tr.net.musa.order.client.payment.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

/**
 * Charge request sent to the Payment Gateway.
 *
 * @param orderId      Idempotency key: the gateway de-duplicates charges per order.
 * @param customerId   Gateway customer identifier.
 * @param amount       Total amount to charge
 * @param currency     Currency code (e.g. "USD").
 */
public record ChargeRequest(

        @NotBlank
        String orderId,

        @NotBlank
        String customerId,

        @DecimalMin("0.01")
        BigDecimal amount,

        @NotBlank
        String currency

) {}
