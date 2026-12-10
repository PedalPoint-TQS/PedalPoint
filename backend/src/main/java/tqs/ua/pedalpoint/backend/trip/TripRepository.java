package tqs.ua.pedalpoint.backend.trip;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TripRepository extends JpaRepository<Trip, Long> {

    long countByUserEmailAndStatus(String userEmail, TripStatus status);

    List<Trip> findByUserEmailAndStatus(String userEmail, TripStatus status);

    /** The user's trips with their e-bike and hubs, in one query (the API returns all of them). */
    @EntityGraph(attributePaths = { "bike", "startHub", "endHub" })
    List<Trip> findByUserEmail(String userEmail);
}
