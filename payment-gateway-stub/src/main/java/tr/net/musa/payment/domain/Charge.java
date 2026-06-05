package tr.net.musa.payment.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;


/**
 * JPA entity representing a charge processed by the payment gateway stub.
 *
 * <p>Persisted to the payment_charges table. {@code paymentId} is the
 * primary key, e.g. "PAY-ABCD1234". {@code orderId} carries a unique constraint
 * that enforces idempotency, one charge per order.
 * </p>
 */
@Entity
@Table(name = "payment_charges")
@Getter
@Setter
@NoArgsConstructor
public class Charge {

    /** Synthetic payment identifier, e.g. "PAY-ABCD1234". */
    @Id
    @Column(name = "payment_id", length = 20, nullable = false, updatable = false)
    private String paymentId;

    /** Idempotency key — one charge per order. */
    @Column(name = "order_id", nullable = false, unique = true, updatable = false)
    private String orderId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private String customerId;

    /** Current lifecycle status. */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ChargeStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public Charge(String paymentId, String orderId, String customerId, ChargeStatus status) {
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.customerId = customerId;
        this.status = status;
        this.createdAt = Instant.now();
    }
}