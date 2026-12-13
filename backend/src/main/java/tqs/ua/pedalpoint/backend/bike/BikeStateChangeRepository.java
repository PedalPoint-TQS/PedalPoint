package tqs.ua.pedalpoint.backend.bike;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BikeStateChangeRepository extends JpaRepository<BikeStateChange, Long> {

    /** The history of one e-bike, oldest first (the id orders changes recorded at the same time). */
    List<BikeStateChange> findByBikeIdOrderByChangedAtAscIdAsc(Long bikeId);
}
