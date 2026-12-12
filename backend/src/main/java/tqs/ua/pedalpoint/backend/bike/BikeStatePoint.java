package tqs.ua.pedalpoint.backend.bike;

import java.time.Instant;

/** An e-bike entered {@code state} at {@code at}, read from its state history (PDP-459) for the KPIs (PDP-460). */
public record BikeStatePoint(Long bikeId, BikeState state, Instant at) {
}
