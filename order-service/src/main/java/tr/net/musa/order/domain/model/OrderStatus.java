package tr.net.musa.order.domain.model;

/**
 * Lifecycle states of an Order through the saga.
 */
public enum OrderStatus {

    /** Order received; saga not yet started. */
    PENDING,

    /** Inventory has been reserved; payment not yet processed. */
    INVENTORY_RESERVED,

    /** All saga steps succeeded. Terminal success state. */
    CONFIRMED,

    /** A step failed and compensating transactions are being executed*/
    COMPENSATING,

    /** Saga failed and all possible compensations have been applied. Terminal failure state. */
    FAILED
}
