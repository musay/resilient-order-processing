package tr.net.musa.order.web.dto;

import tr.net.musa.order.domain.model.Order;
import tr.net.musa.order.domain.model.OrderItem;
import tr.net.musa.order.domain.model.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;


public record OrderResponse(
        UUID orderId,
        String customerId,
        OrderStatus status,
        BigDecimal totalAmount,
        String reservationId,
        String paymentId,
        String failureReason,
        List<ItemResponse> items,
        Instant createdAt
) {
    public record ItemResponse(
            String productId,
            String productName,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal lineTotal
    ) {}

    public static OrderResponse from(Order order) {
        List<ItemResponse> items = order.getItems().stream()
                .map(OrderResponse::toItemResponse)
                .toList();
        return new OrderResponse(
                order.getId(),
                order.getCustomerId(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getReservationId(),
                order.getPaymentId(),
                order.getFailureReason(),
                items,
                order.getCreatedAt()
        );
    }

    private static ItemResponse toItemResponse(OrderItem item) {
        return new ItemResponse(
                item.productId(),
                item.productName(),
                item.quantity(),
                item.unitPrice(),
                item.lineTotal()
        );
    }
}
