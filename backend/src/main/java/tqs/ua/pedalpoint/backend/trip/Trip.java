package tqs.ua.pedalpoint.backend.trip;

import java.math.BigDecimal;
import java.time.Instant;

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
import jakarta.persistence.Table;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.hub.Hub;

/** A trip on an e-bike, from its unlock at a hub (US-06) until it is locked at a hub (US-07). */
@Entity
@Table(name = "trip")
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Email of the user, as in the subject of the JWT. */
    @Column(name = "user_email", nullable = false, length = 254)
    private String userEmail;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bike_id")
    private Bike bike;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "start_hub_id")
    private Hub startHub;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "end_hub_id")
    private Hub endHub;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TripStatus status;

    /** Minutes over the included time (US-12); null while the trip is active. */
    @Column(name = "overtime_minutes")
    private Integer overtimeMinutes;

    /** Price of the overtime minutes (US-12); null while the trip is active. */
    @Column(name = "overtime_cost", precision = 8, scale = 2)
    private BigDecimal overtimeCost;

    protected Trip() {
        // for JPA
    }

    public Trip(String userEmail, Bike bike, Hub startHub, Instant startedAt) {
        this.userEmail = userEmail;
        this.bike = bike;
        this.startHub = startHub;
        this.startedAt = startedAt;
        this.status = TripStatus.ACTIVE;
    }

    public void end(Hub hub, Instant at) {
        this.endHub = hub;
        this.endedAt = at;
        this.status = TripStatus.ENDED;
    }

    /** The overtime of the ended trip (US-12, R12). */
    public void recordOvertime(int minutes, BigDecimal cost) {
        this.overtimeMinutes = minutes;
        this.overtimeCost = cost;
    }

    public boolean belongsTo(String email) {
        return userEmail.equals(email);
    }

    public boolean isActive() {
        return status == TripStatus.ACTIVE;
    }

    public Long getId() {
        return id;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public Bike getBike() {
        return bike;
    }

    public Hub getStartHub() {
        return startHub;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Hub getEndHub() {
        return endHub;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public TripStatus getStatus() {
        return status;
    }

    public Integer getOvertimeMinutes() {
        return overtimeMinutes;
    }

    public BigDecimal getOvertimeCost() {
        return overtimeCost;
    }
}
