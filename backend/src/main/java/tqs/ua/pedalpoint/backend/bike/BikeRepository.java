package tqs.ua.pedalpoint.backend.bike;

import java.util.Collection;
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

    /** E-bikes of a type at a hub in one of the states; used to count the e-bikes that can serve a booking. */
    List<Bike> findByHubIdAndTypeAndStateIn(Long hubId, BikeType type, Collection<BikeState> states);

    /** The most charged e-bike of a type at a hub, in the state and at or above the battery; for booking assignment. */
    Optional<Bike> findFirstByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
            Long hubId, BikeType type, BikeState state, int minBatteryLevel);
}
