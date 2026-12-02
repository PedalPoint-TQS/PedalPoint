package tqs.ua.pedalpoint.backend.bike;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BikeRepository extends JpaRepository<Bike, Long> {

    Optional<Bike> findByCode(String code);

    boolean existsByCode(String code);

    List<Bike> findByHubIdAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
            Long hubId, BikeState state, int minBatteryLevel);

    List<Bike> findByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
            Long hubId, BikeType type, BikeState state, int minBatteryLevel);

    /** E-bikes parked at a hub in any state except {@code state}; used to count the docks in use. */
    long countByHubIdAndStateNot(Long hubId, BikeState state);
}
