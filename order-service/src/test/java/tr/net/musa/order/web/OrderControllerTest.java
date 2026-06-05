package tr.net.musa.order.web;

import tr.net.musa.order.saga.SagaResult;
import tr.net.musa.order.service.OrderService;
import tr.net.musa.order.domain.model.Order;
import tr.net.musa.order.domain.model.OrderItem;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;


@WebMvcTest({OrderController.class, GlobalExceptionHandler.class})
@DisplayName("OrderController")
class OrderControllerTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean OrderService orderService;

    private static final String VALID_REQUEST = """
            {
              "customerId": "customer-42",
              "items": [
                {
                  "productId": "prod-1",
                  "productName": "Widget Pro",
                  "quantity": 2,
                  "unitPrice": 49.99
                }
              ]
            }
            """;

    @Test
    @DisplayName("POST /orders returns 201 with order body on saga success")
    void shouldReturn201OnSuccess() throws Exception {
        var orderId = UUID.randomUUID();
        var order = Order.create("customer-42",
                List.of(new OrderItem("prod-1", "Widget Pro", 2, new BigDecimal("49.99"))));

        when(orderService.placeOrder(any()))
                .thenReturn(new SagaResult.Success(orderId, "res-abc", "pay-xyz"));
        when(orderService.getOrder(orderId)).thenReturn(order);

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andDo(print())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value("customer-42"))
                .andExpect(jsonPath("$.status").value("PENDING")) // order mock is in PENDING
                .andExpect(jsonPath("$.totalAmount").value(99.98));
    }

    @Test
    @DisplayName("POST /orders returns 503 with ProblemDetail on saga failure")
    void shouldReturn503OnSagaFailure() throws Exception {
        var orderId = UUID.randomUUID();

        when(orderService.placeOrder(any()))
                .thenReturn(new SagaResult.Failure(
                        orderId,
                        "Payment gateway timeout",
                        SagaResult.FailureStage.PAYMENT_PROCESSING,
                        true));

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_REQUEST))
                .andDo(print())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Order Processing Failed"))
                .andExpect(jsonPath("$.detail").value("Payment gateway timeout"))
                .andExpect(jsonPath("$.failureStage").value("PAYMENT_PROCESSING"))
                .andExpect(jsonPath("$.compensated").value(true));
    }

    @Test
    @DisplayName("POST /orders returns 400 with validation errors on invalid request")
    void shouldReturn400OnValidationFailure() throws Exception {
        var invalidRequest = """
                {
                  "customerId": "",
                  "items": []
                }
                """;

        mockMvc.perform(post("/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidRequest))
                .andDo(print())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.type").value("/problems/validation-error"));
    }

    @Test
    @DisplayName("GET /orders/{id} returns 404 for unknown order")
    void shouldReturn404ForUnknownOrder() throws Exception {
        var unknownId = UUID.randomUUID();

        when(orderService.getOrder(unknownId))
                .thenThrow(new java.util.NoSuchElementException("Order not found: " + unknownId));

        mockMvc.perform(get("/orders/{id}", unknownId))
                .andDo(print())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"));
    }
}
