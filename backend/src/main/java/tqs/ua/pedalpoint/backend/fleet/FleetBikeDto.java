package tqs.ua.pedalpoint.backend.fleet;

import io.swagger.v3.oas.annotations.media.Schema;
import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;

/** An e-bike as the operator sees it: with its state and hub (hubId and hub are null while it is in use). */
public record FleetBikeDto(Long id, String code, BikeType type, BikeState state, int batteryLevel,
        @Schema(description = "Id of the hub where the e-bike is parked; null while it is in use", nullable = true)
        Long hubId,
        @Schema(description = "Name of the hub where the e-bike is parked; null while it is in use", nullable = true)
        String hub) {

    /** Must be called while the session is open, or with the hub already loaded: it is a lazy association. */
    static FleetBikeDto from(Bike bike) {
        Hub hub = bike.getHub();
        return new FleetBikeDto(bike.getId(), bike.getCode(), bike.getType(), bike.getState(),
                bike.getBatteryLevel(), hub == null ? null : hub.getId(), hub == null ? null : hub.getName());
    }
}
