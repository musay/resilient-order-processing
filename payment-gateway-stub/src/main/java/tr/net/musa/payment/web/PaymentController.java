package tr.net.musa.payment.web;

import tr.net.musa.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Payment Gateway REST controller
 *
 * <p>Endpoints:</p>
 * <ul>
 *   <li>{@code POST /payments/charge} - Charge a customer for an order.</li>
 *   <li>{@code POST /payments/refund} - Refund a previously charged payment.</li>
 * </ul>
 */
@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
@Slf4j
public class PaymentController {

    private final PaymentService paymentService;

    @PostMapping("/charge")
    public ResponseEntity<Map<String, String>> charge(@RequestBody Map<String, Object> request) {
        String orderId = (String) request.get("orderId");
        String customerId = (String) request.get("customerId");
        BigDecimal amount = new BigDecimal(request.get("amount").toString());

        log.info("[PaymentController] Charge request orderId={} customerId={} amount={}",
                orderId, customerId, amount);

        String paymentId = paymentService.charge(orderId, customerId, amount);

        return ResponseEntity.ok(Map.of(
                "paymentId", paymentId,
                "status", "SUCCEEDED",
                "maskedCard", "**** **** **** 1234"
        ));
    }

    @PostMapping("/refund")
    public ResponseEntity<Void> refund(@RequestBody Map<String, Object> request) {
        String paymentId = (String) request.get("paymentId");
        BigDecimal amount = new BigDecimal(request.get("amount").toString());

        log.info("[PaymentController] Refund request paymentId={} amount={}", paymentId, amount);

        paymentService.refund(paymentId, amount);
        return ResponseEntity.noContent().build();
    }
}
