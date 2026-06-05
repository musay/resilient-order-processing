package tr.net.musa.order.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/**
 * An embeddable line item within an Order.
 *
 * @param productId   Identifier of the product in the catalogue service.
 * @param productName Denormalised name
 * @param quantity    Number of units ordered.
 * @param unitPrice   Price per unit at order-placement time
 */
@Embeddable
public record OrderItem(

        @Column(name = "product_id", nullable = false)
        String productId,

        @Column(name = "product_name", nullable = false)
        String productName,

        @Column(nullable = false)
        int quantity,

        @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
        BigDecimal unitPrice

) {
    public BigDecimal lineTotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
