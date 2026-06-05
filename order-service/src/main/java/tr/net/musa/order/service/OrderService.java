package tr.net.musa.order.service;

import tr.net.musa.order.domain.event.OutboxEvent;
import tr.net.musa.order.domain.model.Order;
import tr.net.musa.order.domain.model.OrderItem;
import tr.net.musa.order.repository.OrderRepository;
import tr.net.musa.order.repository.OutboxEventRepository;
import tr.net.musa.order.saga.OrderSaga;
import tr.net.musa.order.saga.SagaResult;
import tr.net.musa.order.web.dto.PlaceOrderRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Application service coordinating the Order aggregate lifecycle.
 *
 * <p>Note that the initial Order.create() + outbox write and the saga's
 * internal state changes each run in their own transactions. This is intentional.
 * The "place order" transaction completes first and then the saga runs.
 * If the saga itself fails after partial completion, the outbox ensures the failure event is published reliably.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {

    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final OrderSaga orderSaga;
    private final ObjectMapper objectMapper;

    /**
     * Places a new order by creating the Order aggregate and writing an OrderCreated outbox event same transaction.
     * Then runs the saga which reserves inventory and charges payment.
     *
     * @param  request Validated placement request from the controller.
     * @return The saga result. SagaResult.Success or SagaResult.Failure.
     */
    @Transactional
    public SagaResult placeOrder(PlaceOrderRequest request) {
        List<OrderItem> items = request.items().stream()
                .map(i -> new OrderItem(i.productId(), i.productName(), i.quantity(), i.unitPrice()))
                .toList();

        Order order = Order.create(request.customerId(), items);

        // Persist the new Order and write OrderCreated event. atomically in this transaction.
        orderRepository.save(order);
        outboxEventRepository.save(buildOrderCreatedEvent(order));

        log.info("[OrderService] Persisted orderId={} — starting saga", order.getId());

        // Run the saga. The saga operates in its own @Transactional context,
        // so any exception it throws here will roll back only the saga's transaction,
        // not the already-committed order creation above.
        return orderSaga.execute(order);
    }

    /**
     * Retrieves an order by ID for status polling.
     *
     * @throws NoSuchElementException if the order does not exist.
     */
    @Transactional(readOnly = true)
    public Order getOrder(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new NoSuchElementException("Order not found: " + orderId));
    }

    private OutboxEvent buildOrderCreatedEvent(Order order) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(Map.of(
                    "orderId", order.getId().toString(),
                    "customerId", order.getCustomerId(),
                    "totalAmount", order.getTotalAmount().toPlainString(),
                    "itemCount", order.getItems().size()
            ));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialise OrderCreated payload", ex);
        }
        return OutboxEvent.create(order.getId().toString(), "Order", "OrderCreated", payload);
    }
}
