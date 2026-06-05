package tr.net.musa.payment.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Spring Data JPA repository for {@link Charge} entities.
 */
public interface ChargeRepository extends JpaRepository<Charge, String> {

    /**
     * Finds a charge by order ID and a specific status.
     * Used for idempotency: passing {@link ChargeStatus#CHARGED} ensures only
     * successful charges prevent re-processing.
     *
     */
    Optional<Charge> findByOrderIdAndStatus(String orderId, ChargeStatus status);
}
