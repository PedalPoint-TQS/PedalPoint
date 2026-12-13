package tqs.ua.pedalpoint.backend.bike;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import tqs.ua.pedalpoint.backend.hub.Hub;

@Entity
@Table(name = "bike")
public class Bike {

    /** Lock state reported by an e-bike locked at a dock. */
    public static final String LOCKED = "LOCKED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BikeType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BikeState state;

    @Column(name = "battery_level", nullable = false)
    private int batteryLevel;

    /** Hub where the e-bike is parked; null while it is in use. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "hub_id")
    private Hub hub;

    @Column(name = "last_telemetry_at")
    private Instant lastTelemetryAt;

    /** Hub reported by the last telemetry reading, kept also during a trip; null when not at a hub. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_hub_id")
    private Hub reportedHub;

    /** Lock state reported by the last telemetry reading, for example LOCKED; null when unknown. */
    @Column(name = "lock_state", length = 20)
    private String lockState;

    /**
     * Optimistic lock (PDP-470): a transaction that changed this e-bike fails when another one changed it first, so an
     * unlock, the end of a trip and a telemetry reading never overwrite each other.
     */
    @Version
    @Column(nullable = false)
    private long version;

    /**
     * History of the state (PDP-459), written only by {@link #changeState}. Lazy and never read by the application:
     * a change added to the uninitialized collection is queued and persisted at flush without loading the history.
     */
    @OneToMany(mappedBy = "bike", cascade = CascadeType.PERSIST, fetch = FetchType.LAZY)
    private List<BikeStateChange> stateChanges = new ArrayList<>();

    protected Bike() {
        // for JPA
    }

    public Bike(String code, BikeType type, BikeState state, int batteryLevel, Hub hub) {
        this.code = code;
        this.type = type;
        this.batteryLevel = batteryLevel;
        this.hub = hub;
        changeState(state);
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public BikeType getType() {
        return type;
    }

    public BikeState getState() {
        return state;
    }

    public int getBatteryLevel() {
        return batteryLevel;
    }

    public Hub getHub() {
        return hub;
    }

    public Instant getLastTelemetryAt() {
        return lastTelemetryAt;
    }

    public Hub getReportedHub() {
        return reportedHub;
    }

    public String getLockState() {
        return lockState;
    }

    /** True when the last telemetry reading says the e-bike is locked at a hub (R9). */
    public boolean isLockedAtHub() {
        return LOCKED.equals(lockState) && reportedHub != null;
    }

    /**
     * Applies a telemetry reading: battery, time of the reading, reported hub and lock state and, when the e-bike
     * is docked, the hub where it is parked.
     * An e-bike in use has no hub, so a hub in the reading is ignored for it (a trip ends through the trip rules).
     * Then the charging rule: docked and available below {@code minBattery} it goes to CHARGING, and it goes back
     * to AVAILABLE when it reaches {@code minBattery}. An e-bike in use, booked, in maintenance or retired never
     * changes state because of its battery.
     */
    public void recordTelemetry(int battery, Hub reportedHub, String lock, Instant at, int minBattery) {
        this.batteryLevel = battery;
        this.lastTelemetryAt = at;
        this.reportedHub = reportedHub;
        this.lockState = lock;
        if (state != BikeState.IN_USE && reportedHub != null) {
            this.hub = reportedHub;
        }
        if (state == BikeState.AVAILABLE && battery < minBattery) {
            changeState(BikeState.CHARGING);
        } else if (state == BikeState.CHARGING && battery >= minBattery) {
            changeState(BikeState.AVAILABLE);
        }
    }

    /**
     * Unlocks the e-bike for a trip (US-06): it becomes IN_USE and leaves its hub. The last reported position is
     * cleared, so the trip can only end after a new reading that says the e-bike is locked at a hub.
     */
    public void startTrip() {
        changeState(BikeState.IN_USE);
        this.hub = null;
        this.reportedHub = null;
        this.lockState = null;
    }

    /**
     * Parks the e-bike at the end of a trip (US-07): AVAILABLE at the hub, or CHARGING when its battery is below
     * {@code minBattery} (R23).
     */
    public void endTripAt(Hub endHub, int minBattery) {
        this.hub = endHub;
        changeState(parkedState(minBattery));
    }

    /**
     * Takes the e-bike out of the fleet (US-18, R27): RETIRED. It keeps its hub, but a retired e-bike is not
     * listed and does not take a dock. The service decides which states can be retired.
     */
    public void retire() {
        changeState(BikeState.RETIRED);
    }

    /**
     * Brings a retired e-bike back (US-18, R27): AVAILABLE, or CHARGING when its battery is below
     * {@code minBattery}. With an open maintenance ticket it goes straight to MAINTENANCE (R19), so the history has
     * one change and no AVAILABLE period that never existed.
     */
    public void reactivate(int minBattery, boolean hasOpenTicket) {
        changeState(hasOpenTicket ? BikeState.MAINTENANCE : parkedState(minBattery));
    }

    /** Assigns the e-bike to a booking 10 minutes before its start (US-05, R6): only an AVAILABLE e-bike. */
    public void reserve() {
        if (state != BikeState.AVAILABLE) {
            throw new IllegalStateException("Only an AVAILABLE e-bike can be reserved, " + code + " is " + state);
        }
        changeState(BikeState.RESERVED);
    }

    /** The booking of a RESERVED e-bike was cancelled or expired: it is AVAILABLE again. */
    public void release() {
        if (state == BikeState.RESERVED) {
            changeState(BikeState.AVAILABLE);
        }
    }

    /**
     * A maintenance ticket was opened (US-25, R19): the e-bike goes to MAINTENANCE and is not listed or booked.
     * Only an e-bike that is parked and not reserved can go to maintenance: AVAILABLE, CHARGING or already MAINTENANCE.
     */
    public void startMaintenance() {
        if (state != BikeState.AVAILABLE && state != BikeState.CHARGING && state != BikeState.MAINTENANCE) {
            throw new IllegalStateException("A " + state + " e-bike cannot go to maintenance, " + code);
        }
        changeState(BikeState.MAINTENANCE);
    }

    /**
     * The last open ticket was closed (US-26, R19): an e-bike in MAINTENANCE becomes AVAILABLE, or CHARGING when its
     * battery is below {@code minBattery}. An e-bike retired while it had tickets stays RETIRED.
     */
    public void endMaintenance(int minBattery) {
        if (state == BikeState.MAINTENANCE) {
            changeState(parkedState(minBattery));
        }
    }

    /** The state changes recorded since this object was created or loaded; for tests, never for the history. */
    List<BikeStateChange> stateChanges() {
        return Collections.unmodifiableList(stateChanges);
    }

    /** State of a parked e-bike that is free to use: CHARGING below {@code minBattery}, otherwise AVAILABLE (R23). */
    private BikeState parkedState(int minBattery) {
        return batteryLevel < minBattery ? BikeState.CHARGING : BikeState.AVAILABLE;
    }

    /** The only place where the state changes, so that every change is recorded (PDP-459); no record without one. */
    private void changeState(BikeState next) {
        if (next == state) {
            return;
        }
        stateChanges.add(new BikeStateChange(this, state, next));
        this.state = next;
    }
}
