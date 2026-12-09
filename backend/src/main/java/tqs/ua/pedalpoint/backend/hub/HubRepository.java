package tqs.ua.pedalpoint.backend.hub;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface HubRepository extends JpaRepository<Hub, Long> {

    List<Hub> findAllByOrderByNameAsc();

    Optional<Hub> findByName(String name);

    boolean existsByNameIgnoreCase(String name);

    /**
     * The hub, locked (SELECT ... FOR UPDATE) until the end of the transaction. Bookings at the same hub are made one
     * at a time, so two users cannot both take the last free e-bike (US-05, R5).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Hub h where h.id = :id")
    Optional<Hub> findByIdForUpdate(@Param("id") Long id);
}
