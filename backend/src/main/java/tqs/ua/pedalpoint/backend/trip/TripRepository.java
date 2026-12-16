package tqs.ua.pedalpoint.backend.trip;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface TripRepository extends JpaRepository<Trip, Long> {

    long countByUserEmailAndStatus(String userEmail, TripStatus status);

    List<Trip> findByUserEmailAndStatus(String userEmail, TripStatus status);

    /**
     * The trip with a row lock (SELECT ... FOR UPDATE) until the end of the transaction (PDP-470): when the same trip
     * is ended twice at the same time, the second request waits, then finds it ended.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findByIdForUpdate(@Param("id") Long id);

    /** The user's trips with their e-bike and hubs, in one query (the API returns all of them). */
    @EntityGraph(attributePaths = { "bike", "startHub", "endHub" })
    List<Trip> findByUserEmail(String userEmail);

    /** Start times of the trips started in [start, end), for the trips per day (PDP-460). */
    @Query("SELECT t.startedAt FROM Trip t WHERE t.startedAt >= :start AND t.startedAt < :end")
    List<Instant> findStartTimes(@Param("start") Instant start, @Param("end") Instant end);
}
