package tr.net.musa.order.exception;

/**
 * Thrown when the Inventory Service is unavailable or returns a non-2xx response.
 * The saga catches this to avoid reserving inventory when stock is unknown.
 */
public class InventoryUnavailableException extends RuntimeException {

    public InventoryUnavailableException(String message) {
        super(message);
    }

    public InventoryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
