package tr.net.musa.order.client.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * Request sent to the Inventory Service to reserve stock for an order.
 *
 * @param orderId    Used as an idempotency key — the inventory service de-duplicates
 *                   on this field so duplicate calls (e.g., outbox retry) don't
 *                   double-reserve stock.
 * @param lineItems  The products and quantities to reserve.
 */
public record ReserveInventoryRequest(

        @NotBlank
        String orderId,

        @NotEmpty
        List<LineItemRequest> lineItems

) {
    /**
     * @param productId Product to reserve.
     * @param quantity  Units to reserve.
     */
    public record LineItemRequest(
            @NotBlank String productId,
            int quantity
    ) {}
}
