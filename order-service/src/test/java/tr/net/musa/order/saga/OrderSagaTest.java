package tr.net.musa.order.saga;

import tr.net.musa.order.client.inventory.InventoryClient;
import tr.net.musa.order.client.inventory.dto.ReserveInventoryResponse;
import tr.net.musa.order.client.payment.PaymentClient;
import tr.net.musa.order.client.payment.dto.ChargeResponse;
import tr.net.musa.order.domain.model.Order;
import tr.net.musa.order.domain.model.OrderItem;
import tr.net.musa.order.domain.model.OrderStatus;
import tr.net.musa.order.exception.InventoryUnavailableException;
import tr.net.musa.order.exception.PaymentException;
import tr.net.musa.order.repository.OrderRepository;
import tr.net.musa.order.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;


@ExtendWith(MockitoExtension.class)
@DisplayName("OrderSaga")
class OrderSagaTest {

    @Mock private OrderRepository orderRepository;
    @Mock private OutboxEventRepository outboxEventRepository;
    @Mock private InventoryClient inventoryClient;
    @Mock private PaymentClient paymentClient;

    private OrderSaga saga;
    private Order order;

    @BeforeEach
    void setUp() {
        saga = new OrderSaga(orderRepository, outboxEventRepository,
                inventoryClient, paymentClient, new ObjectMapper());

        order = Order.create("customer-42", List.of(
                new OrderItem("prod-1", "Widget Pro", 2, new BigDecimal("49.99"))
        ));
    }

    @Nested
    @DisplayName("Happy path")
    class HappyPath {

        @Test
        @DisplayName("should confirm order when inventory and payment both succeed")
        void shouldConfirmOrder() {
            // Arrange
            when(inventoryClient.reserve(any()))
                    .thenReturn(new ReserveInventoryResponse("res-abc", "Reserved"));
            when(paymentClient.charge(any()))
                    .thenReturn(new ChargeResponse("pay-xyz", "SUCCEEDED", "**** 4242"));
            when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Act
            SagaResult result = saga.execute(order);

            // Assert
            assertThat(result).isInstanceOf(SagaResult.Success.class);
            var success = (SagaResult.Success) result;
            assertThat(success.orderId()).isEqualTo(order.getId());
            assertThat(success.reservationId()).isEqualTo("res-abc");
            assertThat(success.paymentId()).isEqualTo("pay-xyz");

            assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(order.getReservationId()).isEqualTo("res-abc");
            assertThat(order.getPaymentId()).isEqualTo("pay-xyz");
            verify(outboxEventRepository, times(1)).save(
                    argThat(e -> "OrderConfirmed".equals(e.getEventType())));

            verify(inventoryClient, never()).release(any());
            verify(paymentClient, never()).refund(any());
        }
    }

    @Nested
    @DisplayName("Inventory failure")
    class InventoryFailure {

        @Test
        @DisplayName("should fail order without compensation when inventory is down")
        void shouldFailWithoutCompensation() {
            // Arrange
            when(inventoryClient.reserve(any()))
                    .thenThrow(new InventoryUnavailableException("Connection refused"));
            when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Act
            SagaResult result = saga.execute(order);

            // Assert
            assertThat(result).isInstanceOf(SagaResult.Failure.class);
            var failure = (SagaResult.Failure) result;
            assertThat(failure.stage()).isEqualTo(SagaResult.FailureStage.INVENTORY_RESERVATION);
            assertThat(failure.compensated()).isFalse(); // nothing to compensate

            assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);

            // No payment was attempted
            verifyNoInteractions(paymentClient);
            // No compensation attempted
            verify(inventoryClient, never()).release(any());

            // OrderFailed event written
            verify(outboxEventRepository, times(1)).save(
                    argThat(e -> "OrderFailed".equals(e.getEventType())));
        }
    }

    @Nested
    @DisplayName("Payment failure")
    class PaymentFailure {

        @Test
        @DisplayName("should compensate by releasing inventory when payment fails")
        void shouldCompensateInventoryOnPaymentFailure() {
            // Arrange
            when(inventoryClient.reserve(any()))
                    .thenReturn(new ReserveInventoryResponse("res-abc", "Reserved"));
            when(paymentClient.charge(any()))
                    .thenThrow(new PaymentException("Gateway timeout"));
            when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            doNothing().when(inventoryClient).release(any());

            // Act
            SagaResult result = saga.execute(order);

            // Assert
            assertThat(result).isInstanceOf(SagaResult.Failure.class);
            var failure = (SagaResult.Failure) result;
            assertThat(failure.stage()).isEqualTo(SagaResult.FailureStage.PAYMENT_PROCESSING);
            assertThat(failure.compensated()).isTrue(); // inventory was released

            assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);

            verify(inventoryClient, times(1)).release("res-abc");

            verify(outboxEventRepository, times(1)).save(
                    argThat(e -> "OrderFailed".equals(e.getEventType())));

            verify(outboxEventRepository, never()).save(
                    argThat(e -> "OrderConfirmed".equals(e.getEventType())));
        }

        @Test
        @DisplayName("should mark compensated=false when compensation (inventory release) also fails")
        void shouldHandleDoubleFault() {
            // Arrange. payment AND compensation both fail
            when(inventoryClient.reserve(any()))
                    .thenReturn(new ReserveInventoryResponse("res-abc", "Reserved"));
            when(paymentClient.charge(any()))
                    .thenThrow(new PaymentException("Charge declined"));
            doThrow(new InventoryUnavailableException("Release failed"))
                    .when(inventoryClient).release(any());
            when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Act
            SagaResult result = saga.execute(order);

            // Assert
            assertThat(result).isInstanceOf(SagaResult.Failure.class);
            var failure = (SagaResult.Failure) result;
            assertThat(failure.compensated()).isFalse();
            assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        }
    }
}
