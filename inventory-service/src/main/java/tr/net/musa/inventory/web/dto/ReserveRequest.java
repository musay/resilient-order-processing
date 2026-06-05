package tr.net.musa.inventory.web.dto;

import java.util.List;

public record ReserveRequest(
        String orderId,
        List<LineItem> lineItems
) {
    public record LineItem(String productId, int quantity) {}
}
