package tqs.ua.pedalpoint.backend.payment;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Money of a trip: the deposit held while it is active (US-39) or the overtime charged when it ends (US-12). */
@Entity
@Table(name = "charge")
public class Charge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Email of the user, as in the subject of the JWT. */
    @Column(name = "user_email", nullable = false, length = 254)
    private String userEmail;

    /** Null for a refused deposit: the trip did not start. */
    @Column(name = "trip_id")
    private Long tripId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChargeType type;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal amount;

    @Column(name = "overtime_minutes")
    private Integer overtimeMinutes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ChargeStatus status;

    @Column(name = "gateway_reference", length = 100)
    private String gatewayReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    protected Charge() {
        // for JPA
    }

    private Charge(String userEmail, Long tripId, ChargeType type, BigDecimal amount, Integer overtimeMinutes,
            String gatewayReference, Instant createdAt) {
        this.userEmail = userEmail;
        this.tripId = tripId;
        this.type = type;
        this.amount = amount;
        this.overtimeMinutes = overtimeMinutes;
        this.gatewayReference = gatewayReference;
        this.createdAt = createdAt;
    }

    /** A deposit the gateway holds ({@code reference} not null) or refused (null). */
    public static Charge deposit(String userEmail, Long tripId, BigDecimal amount, String reference, Instant at) {
        Charge charge = new Charge(userEmail, tripId, ChargeType.DEPOSIT, amount, null, reference, at);
        charge.status = reference == null ? ChargeStatus.FAILED : ChargeStatus.HELD;
        return charge;
    }

    /** The overtime of a trip, charged by the gateway ({@code reference} not null) or refused (null). */
    public static Charge overtime(String userEmail, Long tripId, int minutes, BigDecimal amount, String reference,
            Instant at) {
        Charge charge = new Charge(userEmail, tripId, ChargeType.OVERTIME, amount, minutes, reference, at);
        charge.status = reference == null ? ChargeStatus.FAILED : ChargeStatus.CHARGED;
        return charge;
    }

    /** The trip ended: the held deposit is given back. */
    public void release(Instant at) {
        if (status != ChargeStatus.HELD) {
            throw new IllegalStateException("Only a held deposit can be released");
        }
        this.status = ChargeStatus.RELEASED;
        this.releasedAt = at;
    }

    public Long getId() {
        return id;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public Long getTripId() {
        return tripId;
    }

    public ChargeType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Integer getOvertimeMinutes() {
        return overtimeMinutes;
    }

    public ChargeStatus getStatus() {
        return status;
    }

    public String getGatewayReference() {
        return gatewayReference;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }
}
