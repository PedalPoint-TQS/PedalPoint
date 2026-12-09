package tqs.ua.pedalpoint.backend.fleet;

import tqs.ua.pedalpoint.backend.hub.Hub;

/** A hub as the operator sees it after registering it (US-16). */
public record FleetHubDto(Long id, String name, double latitude, double longitude, int capacity) {

    static FleetHubDto from(Hub hub) {
        return new FleetHubDto(hub.getId(), hub.getName(), hub.getLatitude(), hub.getLongitude(), hub.getCapacity());
    }
}
