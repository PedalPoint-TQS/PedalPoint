package tqs.ua.pedalpoint.backend.bike;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * The fleet as the operator sees it: every e-bike, retired included, with its hub in the same query, ordered by
     * hub name then code (e-bikes in use have no hub and come last). A null filter is not applied.
     */
    @Query("""
            select b from Bike b left join fetch b.hub h
            where (:hubId is null or h.id = :hubId) and (:state is null or b.state = :state)
            order by h.name asc nulls last, b.code asc
            """)
    List<Bike> findFleet(@Param("hubId") Long hubId, @Param("state") BikeState state);
}
