package tr.net.musa.order.web;

import tr.net.musa.order.saga.SagaResult;
import tr.net.musa.order.service.OrderService;
import tr.net.musa.order.web.dto.OrderResponse;
import tr.net.musa.order.web.dto.PlaceOrderRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

/**
 * REST controller for the Order resource.
 *
 * <p>Endpoints:
 * <ul>
 *   <li>{@code POST /orders}: Place a new order, synchronous saga execution.
 *   <li>{@code GET  /orders/{id}}: Retrieve current order status.
 * </ul>
 */
@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
@Slf4j
public class OrderController {

    private final OrderService orderService;

    /**
     * Places a new order.
     *
     * @param request Validated order placement request.
     */
    @PostMapping
    public ResponseEntity<?> placeOrder(@Valid @RequestBody PlaceOrderRequest request) {
        log.info("[OrderController] POST /orders customerId={}", request.customerId());

        SagaResult result = orderService.placeOrder(request);

        return switch (result) {
            case SagaResult.Success s -> {
                var order = orderService.getOrder(s.orderId());
                yield ResponseEntity
                        .created(URI.create("/orders/" + s.orderId()))
                        .body(OrderResponse.from(order));
            }
            case SagaResult.Failure f -> {
                log.warn("[OrderController] Saga failed for orderId={} stage={} compensated={}",
                        f.orderId(), f.stage(), f.compensated());

                var problem = ProblemDetail.forStatus(HttpStatus.SERVICE_UNAVAILABLE);
                problem.setTitle("Order Processing Failed");
                problem.setDetail(f.reason());
                problem.setType(URI.create("/problems/order-processing-failure"));
                problem.setProperty("orderId", f.orderId());
                problem.setProperty("failureStage", f.stage().name());
                problem.setProperty("compensated", f.compensated());
                yield ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
            }
        };
    }

    /**
     * Retrieves an order by ID (for status polling from the frontend).
     *
     * @param orderId The order UUID.
     */
    @GetMapping("/{orderId}")
    public ResponseEntity<OrderResponse> getOrder(@PathVariable UUID orderId) {
        var order = orderService.getOrder(orderId);
        return ResponseEntity.ok(OrderResponse.from(order));
    }
}
