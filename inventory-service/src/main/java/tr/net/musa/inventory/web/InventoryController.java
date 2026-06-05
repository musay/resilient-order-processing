package tr.net.musa.inventory.web;

import tr.net.musa.inventory.service.InventoryService;
import tr.net.musa.inventory.web.dto.ReserveRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Inventory Service REST controller.
 *
 * <p>Endpoints:</p>
 * <ul>
 *   <li>{@code POST   /inventory}: Reserve stock for an order.</li>
 *   <li>{@code DELETE /inventory/{reservationId}}: Release a reservation.</li>
 * </ul>
 */
@RestController
@RequestMapping("/inventory")
@RequiredArgsConstructor
@Slf4j
public class InventoryController {

    private final InventoryService inventoryService;

    @PostMapping("/")
    public ResponseEntity<Map<String, String>> reserve(@RequestBody ReserveRequest request) {
        log.info("[InventoryController] Reserve request for orderId={}", request.orderId());
        try {
            String reservationId = inventoryService.reserve(request.orderId(), request.lineItems());
            return ResponseEntity.ok(Map.of(
                    "reservationId", reservationId,
                    "message", "Inventory reserved successfully"
            ));
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Inventory reservation failed: " + ex.getMessage(), ex);
        }
    }

    @DeleteMapping("/{reservationId}")
    public ResponseEntity<Void> release(@PathVariable String reservationId) {
        log.info("[InventoryController] Release request for reservationId={}", reservationId);
        try {
            inventoryService.release(reservationId);
            return ResponseEntity.noContent().build();
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Inventory release failed: " + ex.getMessage(), ex);
        }
    }
}
