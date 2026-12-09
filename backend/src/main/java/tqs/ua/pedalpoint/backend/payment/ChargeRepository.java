package tqs.ua.pedalpoint.backend.payment;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ChargeRepository extends JpaRepository<Charge, Long> {

    /** The user's charges, the most recent first. */
    List<Charge> findByUserEmailOrderByCreatedAtDescIdDesc(String userEmail);

    Optional<Charge> findByTripIdAndTypeAndStatus(Long tripId, ChargeType type, ChargeStatus status);
}
