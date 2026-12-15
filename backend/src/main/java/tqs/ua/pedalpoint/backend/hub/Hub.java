package tqs.ua.pedalpoint.backend.hub;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "hub")
public class Hub {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(nullable = false)
    private int capacity;

    /** Location of the hub, used to suggest the nearest hub with free docks; null when unknown. */
    private Double latitude;

    private Double longitude;

    protected Hub() {
        // for JPA
    }

    public Hub(String name, int capacity) {
        this.name = name;
        this.capacity = capacity;
    }

    public Hub(String name, int capacity, Double latitude, Double longitude) {
        this(name, capacity);
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getCapacity() {
        return capacity;
    }

    /** US-28 (R29): the university manager changes the number of docks; the service checks the new value. */
    public void changeCapacity(int capacity) {
        this.capacity = capacity;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public boolean hasLocation() {
        return getLatitude() != null && getLongitude() != null;
    }

    /** Great-circle distance in metres (haversine); both hubs must have a location. */
    public double distanceTo(Hub other) {
        // getters, not fields: either hub can be a lazy Hibernate proxy, whose own fields are not loaded
        double earthRadius = 6_371_000;
        double lat1 = getLatitude();
        double lat2 = other.getLatitude();
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(other.getLongitude() - getLongitude());
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * earthRadius * Math.asin(Math.sqrt(a));
    }
}
