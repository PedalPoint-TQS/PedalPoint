package tqs.ua.pedalpoint.backend.booking;

import java.time.Duration;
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
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;

/** A booking of an e-bike type at a hub for a period (US-05). */
@Entity
@Table(name = "booking")
public class Booking {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Email of the user, as in the subject of the JWT. */
    @Column(name = "user_email", nullable = false, length = 254)
    private String userEmail;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "hub_id")
    private Hub hub;

    @Enumerated(EnumType.STRING)
    @Column(name = "bike_type", nullable = false, length = 20)
    private BikeType bikeType;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BookingStatus status;

    /** E-bike assigned 10 minutes before the start (R6); null until then. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_bike_id")
    private Bike assignedBike;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Minutes to pick up the e-bike after the start, from the rules in force when the booking was created (R28). */
    @Column(name = "grace_minutes", nullable = false)
    private int graceMinutes;

    protected Booking() {
        // for JPA
    }

    public Booking(String userEmail, Hub hub, BikeType bikeType, Instant startAt, Instant endAt, Instant createdAt,
            int graceMinutes) {
        this.userEmail = userEmail;
        this.hub = hub;
        this.bikeType = bikeType;
        this.startAt = startAt;
        this.endAt = endAt;
        this.createdAt = createdAt;
        this.graceMinutes = graceMinutes;
        this.status = BookingStatus.CONFIRMED;
    }

    /** The e-bike can be picked up until the start plus the grace period of the booking. */
    public Instant pickUpDeadline() {
        return startAt.plus(Duration.ofMinutes(graceMinutes));
    }

    /** Still confirmed and its pick-up deadline has passed. */
    public boolean isOverdueAt(Instant now) {
        return isConfirmed() && pickUpDeadline().isBefore(now);
    }

    /** Assigns an e-bike to the booking and reserves it (R6). */
    public void assign(Bike bike) {
        bike.reserve();
        this.assignedBike = bike;
    }

    /** The user unlocked the assigned e-bike: the booking is used. */
    public void pickUp() {
        this.status = BookingStatus.PICKED_UP;
    }

    /** Not picked up within the grace period: the assigned e-bike, if any, is free again. */
    public void expire() {
        this.status = BookingStatus.EXPIRED;
        releaseBike();
    }

    /** Cancelled by the user: the assigned e-bike, if any, is free again. */
    public void cancel() {
        this.status = BookingStatus.CANCELLED;
        releaseBike();
    }

    private void releaseBike() {
        if (assignedBike != null) {
            assignedBike.release();
        }
    }

    public boolean isConfirmed() {
        return status == BookingStatus.CONFIRMED;
    }

    public boolean belongsTo(String email) {
        return userEmail.equals(email);
    }

    public Long getId() {
        return id;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public Hub getHub() {
        return hub;
    }

    public BikeType getBikeType() {
        return bikeType;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public Bike getAssignedBike() {
        return assignedBike;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public int getGraceMinutes() {
        return graceMinutes;
    }
}
