package tr.net.musa.order.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * The aggregate root of the Order Processing bounded context.
 *
 * <p>Design notes:
 * <ul>
 *   <li>All state transitions are encapsulated in domain methods. External code may never set status directly.
 *   This enforces the state machine invariant.</li>
 *   <li>totalAmount is derived from line items at construction time and stored as a snapshot,
 *       so pricing changes after order placement do not retroactively affect the order.</li>
 *   <li>The aggregate carries no direct reference to outbox events; the outbox is written
 *       by the saga inside the same DB transaction using a separate repository.</li>
 * </ul>
 */
@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Slf4j
public class Order {

    @Id
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "customer_id", nullable = false)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status;

    /**
     * Line items stored as an element collection. they have no identity
     * outside this aggregate and are always loaded eagerly.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_items", joinColumns = @JoinColumn(name = "order_id"))
    private List<OrderItem> items = new ArrayList<>();

    @Column(name = "total_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalAmount;

    @Column(name = "reservation_id")
    private String reservationId;

    @Column(name = "payment_id")
    private String paymentId;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static Order create(String customerId, List<OrderItem> items) {
        var order = new Order();
        order.id = UUID.randomUUID();
        order.customerId = customerId;
        order.status = OrderStatus.PENDING;
        order.items = new ArrayList<>(items);
        order.totalAmount = items.stream()
                .map(OrderItem::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        order.createdAt = Instant.now();
        order.updatedAt = Instant.now();
        log.info("[Order] Created orderId={} customerId={} total={}", order.id, customerId, order.totalAmount);
        return order;
    }

    public void markInventoryReserved(String reservationId) {
        assertStatus(OrderStatus.PENDING);
        this.reservationId = reservationId;
        this.status = OrderStatus.INVENTORY_RESERVED;
        this.updatedAt = Instant.now();
        log.info("[Order] Inventory reserved orderId={} reservationId={}", id, reservationId);
    }

    public void confirm(String paymentId) {
        assertStatus(OrderStatus.INVENTORY_RESERVED);
        this.paymentId = paymentId;
        this.status = OrderStatus.CONFIRMED;
        this.updatedAt = Instant.now();
        log.info("[Order] Confirmed orderId={} paymentId={}", id, paymentId);
    }

    public void startCompensation(String reason) {
        if (status != OrderStatus.PENDING && status != OrderStatus.INVENTORY_RESERVED) {
            throw new IllegalStateException(
                    "Cannot compensate order in status %s (orderId=%s)".formatted(status, id));
        }
        this.failureReason = reason;
        this.status = OrderStatus.COMPENSATING;
        this.updatedAt = Instant.now();
        log.warn("[Order] Compensation started orderId={} reason={}", id, reason);
    }

    public void fail(String reason) {
        if (status == OrderStatus.CONFIRMED || status == OrderStatus.FAILED) {
            throw new IllegalStateException(
                    "Cannot fail order in terminal status %s (orderId=%s)".formatted(status, id));
        }
        this.failureReason = reason;
        this.status = OrderStatus.FAILED;
        this.updatedAt = Instant.now();
        log.error("[Order] Failed orderId={} reason={}", id, reason);
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    private void assertStatus(OrderStatus expected) {
        if (status != expected) {
            throw new IllegalStateException(
                    "Expected order status %s but was %s (orderId=%s)".formatted(expected, status, id));
        }
    }

    @Override
    public String toString() {
        return "Order{id=%s, status=%s, customerId=%s, total=%s}".formatted(id, status, customerId, totalAmount);
    }
}
