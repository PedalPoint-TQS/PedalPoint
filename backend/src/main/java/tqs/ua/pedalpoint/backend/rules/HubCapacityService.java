package tqs.ua.pedalpoint.backend.rules;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubDto;
import tqs.ua.pedalpoint.backend.hub.HubRepository;

/**
 * US-28 (R29): after a hub is registered, only the university manager changes its capacity. The new capacity is
 * greater than zero (R9) and not below the e-bikes parked at the hub that are not RETIRED, the same count that the
 * free docks use; otherwise e-bikes already parked would have no dock.
 */
@Service
public class HubCapacityService {

    static final String INVALID_CAPACITY = "Capacity must be greater than 0";

    private final HubRepository hubRepository;
    private final BikeRepository bikeRepository;

    public HubCapacityService(HubRepository hubRepository, BikeRepository bikeRepository) {
        this.hubRepository = hubRepository;
        this.bikeRepository = bikeRepository;
    }

    @Transactional
    public HubDto changeCapacity(Long hubId, Integer capacity) {
        if (capacity == null || capacity <= 0) {
            throw new InvalidHubCapacityException(INVALID_CAPACITY);
        }
        Hub hub = hubRepository.findById(hubId).orElseThrow(() -> new HubNotFoundException(hubId));
        long parked = bikeRepository.countByHubIdAndStateNot(hubId, BikeState.RETIRED);
        if (capacity < parked) {
            throw new HubCapacityConflictException("The hub has " + parked + " e-bikes");
        }
        hub.changeCapacity(capacity);
        return HubDto.from(hub);
    }
}
