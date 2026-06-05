package tr.net.musa.order.saga;

import tr.net.musa.order.client.inventory.InventoryClient;
import tr.net.musa.order.client.inventory.dto.ReserveInventoryRequest;
import tr.net.musa.order.client.inventory.dto.ReserveInventoryRequest.LineItemRequest;
import tr.net.musa.order.client.inventory.dto.ReserveInventoryResponse;
import tr.net.musa.order.client.payment.PaymentClient;
import tr.net.musa.order.client.payment.dto.ChargeRequest;
import tr.net.musa.order.client.payment.dto.ChargeResponse;
import tr.net.musa.order.domain.event.OutboxEvent;
import tr.net.musa.order.domain.model.Order;
import tr.net.musa.order.exception.InventoryUnavailableException;
import tr.net.musa.order.exception.PaymentException;
import tr.net.musa.order.repository.OrderRepository;
import tr.net.musa.order.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tr.net.musa.order.domain.model.OrderStatus;

import java.util.Map;

/**
 * Orchestrates the multi-step Order Processing workflow.
 *
 * <h2>Saga Pattern (Orchestration style)</h2>
 * <p>The saga drives each step sequentially. On failure, it executes compensating
 * transactions to undo any completed steps, leaving the system in a consistent state
 * without needing a distributed lock or 2PC.
 *
 * <h2>Step Flow</h2>
 * <p>
 *   [1] Reserve Inventory
 *      fail: markFailed(no compensation needed)
 *      success: [2]
 *   [2] Charge Payment
 *      fail: releaseInventory and markFailed(compensated)
 *      success: [3]
 *   [3] Confirm Order
 *      write OrderConfirmed to Outbox
 * </p>
 *
 * <h2>Atomicity via Transactional Outbox</h2>
 * <p>Every call to "execute" runs inside a single DB transaction.
 * Both the Order state change and the corresponding Outbox event are committed atomically.
 * If the process crashes after commit, the OutboxPublisher will re-publish the event for ensuring no domain events
 * are silently lost.</p>
 *
 * <h2>Partial Failure Handling</h2>
 * <ul>
 *   <li>Inventory down: InventoryUnavailableException or open CB: order fails immediately,
 *       no compensation needed. Nothing was reserved.</li>
 *   <li>Payment slow/down: PaymentException or open CB: inventory reservation is released before marking
 *   the order as failed.</li>
 *   <li>Compensation failure: If the inventory release also fails (double fault), the saga
 *       logs a CRITICAL alert and marks the order as FAILED with compensated=false.
 *       In production, this would trigger an alert to an external system and/or be enqueued for async retry.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OrderSaga {

    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final InventoryClient inventoryClient;
    private final PaymentClient paymentClient;
    private final ObjectMapper objectMapper;

    /**
     * Executes the full order placement saga for the given pre-persisted Order.
     *
     * <p>The Order must already be saved in PENDING state before this method is called..</p>
     *
     * @param  order The pending order to process.
     * @return SagaResult
     */
    @Transactional
    public SagaResult execute(Order order) {
        log.info("[Saga] Starting orderId={} customerId={} total={}",
                order.getId(), order.getCustomerId(), order.getTotalAmount());

        // Step 1: Reserve Inventory
        ReserveInventoryResponse reservation;
        try {
            var reserveRequest = buildReserveRequest(order);
            reservation = inventoryClient.reserve(reserveRequest);
        } catch (InventoryUnavailableException ex) {
            // Inventory failed before anything was charged. no compensation needed.
            log.warn("[Saga] Step 1 FAILED (inventory reservation) orderId={}: {}", order.getId(), ex.getMessage());
            return failOrderNoCompensation(order, ex.getMessage(), SagaResult.FailureStage.INVENTORY_RESERVATION);
        }

        // Persist reservation ID on the order (atomic with subsequent outbox writes in this transaction)
        order.markInventoryReserved(reservation.reservationId());
        orderRepository.save(order);
        log.info("[Saga] Step 1 OK: inventory reserved orderId={} reservationId={}",
                order.getId(), reservation.reservationId());

        // Step 2: Charge Payment
        ChargeResponse charge;
        try {
            var chargeRequest = new ChargeRequest(
                    order.getId().toString(),
                    order.getCustomerId(),
                    order.getTotalAmount(),
                    "USD"
            );
            charge = paymentClient.charge(chargeRequest);
        } catch (PaymentException ex) {
            // Payment failed after inventory was reserved. must compensate.
            log.warn("[Saga] Step 2 FAILED (payment) orderId={}: {}", order.getId(), ex.getMessage());
            return failOrderWithCompensation(order, ex.getMessage());
        }

        // Step 3: Confirm Order
        order.confirm(charge.paymentId());

        // Outbox event written atomically with the order confirmation. no event loss possible.
        publishOrderConfirmed(order);

        orderRepository.save(order);
        log.info("[Saga] Completed OK — orderId={} paymentId={}", order.getId(), charge.paymentId());

        return new SagaResult.Success(order.getId(), reservation.reservationId(), charge.paymentId());
    }

    /**
     * Fails the order without compensation (inventory was never reserved).
     * Writes an OrderFailed outbox event in the same transaction.
     */
    private SagaResult.Failure failOrderNoCompensation(
            Order order, String reason, SagaResult.FailureStage stage) {
        order.fail(reason);
        publishOrderFailed(order, reason);
        orderRepository.save(order);
        return new SagaResult.Failure(order.getId(), reason, stage, false);
    }

    /**
     * Compensates by releasing the inventory reservation, then marks the order as failed.
     *
     * <p>Compensation uses a separate "best-effort" approach: the release is attempted once.
     * If it fails (double-fault scenario), the order is still marked FAILED and a CRITICAL log is emitted.
     *
     * @return SagaResult.Failure with compensated=true/false depending on whether the inventory release succeeded.
     */
    private SagaResult.Failure failOrderWithCompensation(Order order, String reason) {
        order.startCompensation(reason);
        orderRepository.save(order);

        boolean compensated = false;
        try {
            log.info("[Saga] Compensating: releasing reservationId={}", order.getReservationId());
            inventoryClient.release(order.getReservationId());
            compensated = true;
            log.info("[Saga] Compensation OK: reservation released for orderId={}", order.getId());
        } catch (InventoryUnavailableException ex) {
            // Double-fault: payment failed AND we can't release the reservation.
            // The system is in a partially inconsistent state.
            // TODO: this would trigger async retry via a dedicated compensation queue or a scheduled cleanup job.
            log.error("[Saga][CRITICAL] Compensation FAILED for orderId={} reservationId={}. Cause: {}",
                      order.getId(), order.getReservationId(), ex.getMessage());
        }

        order.fail(reason);
        publishOrderFailed(order, reason);
        orderRepository.save(order);

        return new SagaResult.Failure(
                order.getId(), reason, SagaResult.FailureStage.PAYMENT_PROCESSING, compensated);
    }

    /**
     * Writes an OrderConfirmed event to the outbox table.
     * Called inside the active transaction. Atomically committed with the order confirmation.
     */
    private void publishOrderConfirmed(Order order) {
        var payload = toJson(Map.of(
                "orderId", order.getId().toString(),
                "customerId", order.getCustomerId(),
                "paymentId", order.getPaymentId(),
                "reservationId", order.getReservationId(),
                "totalAmount", order.getTotalAmount().toPlainString()
        ));
        outboxEventRepository.save(OutboxEvent.create(
                order.getId().toString(), "Order", "OrderConfirmed", payload));
    }

    /**
     * Writes an OrderFailed event to the outbox table.
     * Downstream services if any, (e.g. notification service) subscribe to this to alert the customer.
     */
    private void publishOrderFailed(Order order, String reason) {
        var payload = toJson(Map.of(
                "orderId", order.getId().toString(),
                "customerId", order.getCustomerId(),
                "reason", reason
        ));
        outboxEventRepository.save(OutboxEvent.create(
                order.getId().toString(), "Order", "OrderFailed", payload));
    }

    private ReserveInventoryRequest buildReserveRequest(Order order) {
        var lineItems = order.getItems().stream()
                .map(item -> new LineItemRequest(item.productId(), item.quantity()))
                .toList();
        return new ReserveInventoryRequest(order.getId().toString(), lineItems);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialise outbox payload", ex);
        }
    }
}
