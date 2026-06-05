package tr.net.musa.order.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record PlaceOrderRequest(

        @NotBlank(message = "customerId is required")
        String customerId,

        @NotEmpty(message = "At least one item is required")
        @Valid
        List<OrderItemRequest> items

) {

    public record OrderItemRequest(

            @NotBlank(message = "productId is required")
            String productId,

            @NotBlank(message = "productName is required")
            String productName,

            @Min(value = 1, message = "quantity must be at least 1")
            int quantity,

            @NotNull
            @DecimalMin(value = "0.01", message = "unitPrice must be positive")
            BigDecimal unitPrice
    ) {}
}
