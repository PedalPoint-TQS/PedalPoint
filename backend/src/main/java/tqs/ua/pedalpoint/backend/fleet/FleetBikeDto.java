package tqs.ua.pedalpoint.backend.fleet;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;

/** An e-bike as the operator sees it: with its state and hub. */
public record FleetBikeDto(Long id, String code, BikeType type, BikeState state, int batteryLevel, Long hubId,
        String hub) {

    /** Must be called while the session is open: the hub is loaded lazily. */
    static FleetBikeDto from(Bike bike) {
        return new FleetBikeDto(bike.getId(), bike.getCode(), bike.getType(), bike.getState(),
                bike.getBatteryLevel(), bike.getHub().getId(), bike.getHub().getName());
    }
}
