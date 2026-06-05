package tr.net.musa.order.client.inventory.dto;

/**
 * Response from the Inventory Service after a successful reservation.
 *
 * @param reservationId Opaque handle used to release the reservation later.
 *                      Stored on the Order for use in compensation.
 * @param message       Human-readable confirmation (useful in logs).
 */
public record ReserveInventoryResponse(
        String reservationId,
        String message
) {}
