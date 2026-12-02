package tqs.ua.pedalpoint.backend.trip;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TripRepository extends JpaRepository<Trip, Long> {

    long countByUserEmailAndStatus(String userEmail, TripStatus status);

    List<Trip> findByUserEmailAndStatus(String userEmail, TripStatus status);
}
