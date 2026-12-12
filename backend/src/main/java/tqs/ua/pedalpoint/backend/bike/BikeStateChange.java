package tqs.ua.pedalpoint.backend.bike;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One change of state of an e-bike (PDP-459), the base for its availability and the fleet KPIs. Created only by
 * {@link Bike} when its state changes; the first record of an e-bike has no old state. The time is set when the
 * record is persisted, from the application clock ({@link BikeStateChangeListener}).
 */
@Entity
@Table(name = "bike_state_change")
@EntityListeners(BikeStateChangeListener.class)
public class BikeStateChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bike_id", nullable = false, updatable = false)
    private Bike bike;

    /** Null for the first record of an e-bike. */
    @Enumerated(EnumType.STRING)
    @Column(name = "old_state", length = 20, updatable = false)
    private BikeState oldState;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_state", nullable = false, length = 20, updatable = false)
    private BikeState newState;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;

    protected BikeStateChange() {
        // for JPA
    }

    BikeStateChange(Bike bike, BikeState oldState, BikeState newState) {
        this.bike = bike;
        this.oldState = oldState;
        this.newState = newState;
    }

    public Long getId() {
        return id;
    }

    public Bike getBike() {
        return bike;
    }

    public BikeState getOldState() {
        return oldState;
    }

    public BikeState getNewState() {
        return newState;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    void stamp(Instant at) {
        if (changedAt == null) {
            this.changedAt = at;
        }
    }
}
