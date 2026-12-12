package tqs.ua.pedalpoint.backend.bike;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BikeStateChangeRepository extends JpaRepository<BikeStateChange, Long> {

    /** The history of one e-bike, oldest first (the id orders changes recorded at the same time). */
    List<BikeStateChange> findByBikeIdOrderByChangedAtAscIdAsc(Long bikeId);

    /**
     * What is needed to know the state of every e-bike during [start, end): the last change of each e-bike before
     * {@code start} (its state when the period starts) and every change inside the period, by e-bike and time. An
     * e-bike registered during the period has no change before it. Changes are inserted in the order they happen, so
     * the highest id before {@code start} is the last one, even when two changes have the same time.
     */
    @Query("""
            SELECT new tqs.ua.pedalpoint.backend.bike.BikeStatePoint(c.bike.id, c.newState, c.changedAt)
            FROM BikeStateChange c
            WHERE c.changedAt < :end
              AND (c.changedAt >= :start
                   OR c.id IN (SELECT MAX(p.id) FROM BikeStateChange p WHERE p.changedAt < :start GROUP BY p.bike.id))
            ORDER BY c.bike.id, c.changedAt, c.id
            """)
    List<BikeStatePoint> findStatesDuring(@Param("start") Instant start, @Param("end") Instant end);
}
