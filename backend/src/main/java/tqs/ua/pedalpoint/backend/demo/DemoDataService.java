package tqs.ua.pedalpoint.backend.demo;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.trip.Trip;
import tqs.ua.pedalpoint.backend.trip.TripRepository;
import tqs.ua.pedalpoint.backend.trip.TripStatus;
import tqs.ua.pedalpoint.backend.user.AppUser;
import tqs.ua.pedalpoint.backend.user.AppUserRepository;
import tqs.ua.pedalpoint.backend.user.RegisterRequest;
import tqs.ua.pedalpoint.backend.user.Role;
import tqs.ua.pedalpoint.backend.user.UserProfile;

/**
 * Representative data for the deployed environment (PDP-53): more hubs and e-bikes in every state, one account per
 * role, accounts for the load test and a short trip history. Everything is synthetic.
 * <p>
 * It only adds what is missing (by hub name, e-bike code and email) and never changes or deletes existing rows, so
 * running it at every startup is safe. The simulator reports the same e-bikes when it runs with
 * {@code SIMULATOR_DEMO_FLEET=true} ({@code DefaultFleet.createWithDemoData}: keep the two in step); the trips of the
 * load test (PDP-55) end with that telemetry.
 */
@Service
@EnableConfigurationProperties(DemoProperties.class)
public class DemoDataService {

    static final String CLIENT_EMAIL = "demo-client@ua.pt";
    static final String LOAD_EMAIL_FORMAT = "load-%02d@ua.pt";
    static final int HISTORY_TRIPS = 6;

    private static final Logger log = LoggerFactory.getLogger(DemoDataService.class);

    /** Name, docks, latitude and longitude. The first three hubs come from the Flyway seed (V2). */
    private static final List<HubSeed> NEW_HUBS = List.of(
            new HubSeed("Pavilhão Multiusos", 30, 40.6246, -8.6532),
            new HubSeed("Campus de Santiago", 30, 40.6300, -8.6575));

    /** Available e-bikes added to each hub; they leave some free docks, because a trip needs one to end. */
    private static final List<FleetSeed> FLEET = List.of(
            new FleetSeed("Residências", 14),
            new FleetSeed("Biblioteca", 9),
            new FleetSeed("Departamento de Informática", 6),
            new FleetSeed("Pavilhão Multiusos", 16),
            new FleetSeed("Campus de Santiago", 15));

    private final DemoProperties properties;
    private final HubRepository hubs;
    private final BikeRepository bikes;
    private final AppUserRepository users;
    private final TripRepository trips;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public DemoDataService(DemoProperties properties, HubRepository hubs, BikeRepository bikes,
            AppUserRepository users, TripRepository trips, PasswordEncoder passwordEncoder, Clock clock) {
        this.properties = properties;
        this.hubs = hubs;
        this.bikes = bikes;
        this.users = users;
        this.trips = trips;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    /** Fails (and so stops the startup) when the password is missing or breaks the registration rule. */
    @Transactional
    public void seed() {
        String password = properties.password();
        if (password == null || password.length() < RegisterRequest.PASSWORD_MIN_LENGTH
                || password.length() > RegisterRequest.PASSWORD_MAX_LENGTH) {
            throw new IllegalStateException("PEDALPOINT_DEMO_PASSWORD must have between "
                    + RegisterRequest.PASSWORD_MIN_LENGTH + " and " + RegisterRequest.PASSWORD_MAX_LENGTH
                    + " characters when PEDALPOINT_DEMO_ENABLED is true");
        }
        int newHubs = seedHubs();
        int newBikes = seedBikes();
        int newUsers = seedUsers(passwordEncoder.encode(password));
        int newTrips = seedTrips();
        log.info("Demo data: {} hubs, {} e-bikes, {} users and {} trips added", newHubs, newBikes, newUsers, newTrips);
    }

    private int seedHubs() {
        int added = 0;
        for (HubSeed seed : NEW_HUBS) {
            if (hubs.findByName(seed.name()).isEmpty()) {
                hubs.save(new Hub(seed.name(), seed.capacity(), seed.latitude(), seed.longitude()));
                added++;
            }
        }
        return added;
    }

    private int seedBikes() {
        int added = 0;
        int n = 0;
        for (FleetSeed seed : FLEET) {
            Hub hub = hubs.findByName(seed.hubName()).orElseThrow();
            for (int i = 0; i < seed.availableBikes(); i++) {
                n++;
                // every sixth is a cargo e-bike; the battery cycles through 60..100, always above the minimum
                BikeType type = typeOf(n);
                added += addBike(bikeCode(n), type, BikeState.AVAILABLE, 60 + (n * 7) % 41, hub);
            }
        }
        // one of each state that is not bookable, to show them in the operator's views
        Hub hub = hubs.findByName("Pavilhão Multiusos").orElseThrow();
        added += addBike("PP-E901", BikeType.E_BIKE, BikeState.CHARGING, 8, hub);
        added += addBike("PP-E902", BikeType.E_BIKE, BikeState.MAINTENANCE, 70, hub);
        added += addBike("PP-E903", BikeType.E_BIKE, BikeState.RETIRED, 55, hub);
        return added;
    }

    private static BikeType typeOf(int n) {
        return n % 6 == 0 ? BikeType.CARGO_E_BIKE : BikeType.E_BIKE;
    }

    private static String bikeCode(int n) {
        return String.format("PP-%s%03d", typeOf(n) == BikeType.CARGO_E_BIKE ? "C" : "E", 100 + n);
    }

    private int addBike(String code, BikeType type, BikeState state, int battery, Hub hub) {
        if (bikes.existsByCode(code)) {
            return 0;
        }
        bikes.save(new Bike(code, type, state, battery, hub));
        return 1;
    }

    private int seedUsers(String passwordHash) {
        int added = addUser("demo-operator@ua.pt", Role.OPERATOR, UserProfile.STAFF, passwordHash);
        added += addUser("demo-technician@ua.pt", Role.TECHNICIAN, UserProfile.STAFF, passwordHash);
        added += addUser("demo-manager@ua.pt", Role.CLIENT_MANAGER, UserProfile.STAFF, passwordHash);
        added += addUser(CLIENT_EMAIL, Role.USER, UserProfile.STUDENT, passwordHash);
        for (int i = 1; i <= properties.loadUsers(); i++) {
            added += addUser(String.format(LOAD_EMAIL_FORMAT, i), Role.USER, UserProfile.STUDENT, passwordHash);
        }
        return added;
    }

    private int addUser(String email, Role role, UserProfile profile, String passwordHash) {
        if (users.existsByEmail(email)) {
            return 0;
        }
        users.save(new AppUser(email, passwordHash, role, profile));
        return 1;
    }

    /** Past trips of the demo client, between hubs, so that "my activity" has something to show. */
    private int seedTrips() {
        if (trips.countByUserEmailAndStatus(CLIENT_EMAIL, TripStatus.ENDED) > 0) {
            return 0;
        }
        List<Hub> hubList = hubs.findAllByOrderByNameAsc();
        Instant now = clock.instant();
        for (int i = 0; i < HISTORY_TRIPS; i++) {
            Bike bike = bikes.findByCode(bikeCode(1 + i)).orElseThrow();
            Hub start = hubList.get(i % hubList.size());
            Hub end = hubList.get((i + 1) % hubList.size());
            Instant startedAt = now.minus(Duration.ofDays(i + 1)).minus(Duration.ofHours(2));
            Trip trip = new Trip(CLIENT_EMAIL, bike, start, startedAt);
            trip.end(end, startedAt.plus(Duration.ofMinutes(12 + 5L * i)));
            trips.save(trip);
        }
        return HISTORY_TRIPS;
    }

    private record HubSeed(String name, int capacity, double latitude, double longitude) {
    }

    private record FleetSeed(String hubName, int availableBikes) {
    }
}
