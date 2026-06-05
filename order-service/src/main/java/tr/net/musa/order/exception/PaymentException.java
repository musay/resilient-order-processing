package tr.net.musa.order.exception;

/**
 * Thrown when the Payment Gateway is unavailable, slow (circuit open), or rejects a charge.
 * The saga catches this to trigger inventory compensation.
 */
public class PaymentException extends RuntimeException {

    public PaymentException(String message) {
        super(message);
    }

    public PaymentException(String message, Throwable cause) {
        super(message, cause);
    }
}
