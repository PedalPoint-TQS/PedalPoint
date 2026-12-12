package tqs.ua.pedalpoint.backend.bike;

import java.time.Clock;

import jakarta.persistence.PrePersist;

/**
 * Sets the time of a {@link BikeStateChange} from the application {@link Clock} when it is persisted, so that
 * {@link Bike} does not need a time in every transition. Created by Hibernate through Spring, which injects the clock.
 */
public class BikeStateChangeListener {

    private final Clock clock;

    public BikeStateChangeListener(Clock clock) {
        this.clock = clock;
    }

    @PrePersist
    void stamp(BikeStateChange change) {
        change.stamp(clock.instant());
    }
}
