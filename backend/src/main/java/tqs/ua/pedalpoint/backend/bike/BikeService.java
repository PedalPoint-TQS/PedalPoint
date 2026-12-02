package tqs.ua.pedalpoint.backend.bike;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;

@Service
public class BikeService {

    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final UsageRulesService usageRules;

    public BikeService(BikeRepository bikeRepository, HubRepository hubRepository, UsageRulesService usageRules) {
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
    }

    /**
     * E-bikes a user can take at a hub: state AVAILABLE and battery at or above the minimum,
     * optionally of one type, with the most charged first.
     */
    @Transactional(readOnly = true)
    public List<BikeDto> findAvailableAtHub(Long hubId, BikeType type) {
        if (!hubRepository.existsById(hubId)) {
            throw new HubNotFoundException(hubId);
        }
        int minBatteryToBook = usageRules.minBatteryToUse();
        List<Bike> bikes = type == null
                ? bikeRepository.findByHubIdAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                        hubId, BikeState.AVAILABLE, minBatteryToBook)
                : bikeRepository.findByHubIdAndTypeAndStateAndBatteryLevelGreaterThanEqualOrderByBatteryLevelDescCodeAsc(
                        hubId, type, BikeState.AVAILABLE, minBatteryToBook);
        return bikes.stream().map(BikeDto::from).toList();
    }

    /** The minimum battery in force (US-28): the e-bikes below it are not listed. */
    public int getMinBatteryToBook() {
        return usageRules.minBatteryToUse();
    }
}
