package tqs.ua.pedalpoint.backend.fleet;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.HubNotFoundException;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.hub.HubRepository;
import tqs.ua.pedalpoint.backend.rules.UsageRulesService;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketStatus;

/** The operator's work on the fleet: register hubs and e-bikes, retire e-bikes and bring them back (US-16 to US-18). */
@Service
public class FleetService {

    static final String HUB_NAME_EXISTS = "Hub name already exists";
    static final String INVALID_CAPACITY = "Capacity must be greater than 0";
    static final String INVALID_LOCATION = "Invalid location";
    static final String CODE_EXISTS = "E-bike code already exists";
    static final String HUB_FULL = "This hub is full";
    static final String RESERVED = "This e-bike is reserved";
    static final String IN_USE = "This e-bike is in use";
    static final String ALREADY_RETIRED = "This e-bike is already retired";
    static final String NOT_RETIRED = "Only a retired e-bike can be reactivated";

    private final BikeRepository bikeRepository;
    private final HubRepository hubRepository;
    private final UsageRulesService usageRules;
    private final TicketRepository ticketRepository;

    public FleetService(BikeRepository bikeRepository, HubRepository hubRepository, UsageRulesService usageRules,
            TicketRepository ticketRepository) {
        this.bikeRepository = bikeRepository;
        this.hubRepository = hubRepository;
        this.usageRules = usageRules;
        this.ticketRepository = ticketRepository;
    }

    /**
     * US-16 (R29): registers a hub. The name is unique ignoring case, the location is a valid latitude (-90 to 90)
     * and longitude (-180 to 180) and the capacity is greater than zero, because a hub without docks cannot receive
     * e-bikes (R9). The new hub has no e-bikes; it is listed to users right away.
     */
    @Transactional
    public FleetHubDto registerHub(RegisterHubRequest request) {
        Double latitude = request.latitude();
        Double longitude = request.longitude();
        if (!isBetween(latitude, -90, 90) || !isBetween(longitude, -180, 180)) {
            throw new InvalidHubException(INVALID_LOCATION);
        }
        if (request.capacity() == null || request.capacity() <= 0) {
            throw new InvalidHubException(INVALID_CAPACITY);
        }
        String name = request.name().trim();
        if (hubRepository.existsByNameIgnoreCase(name)) {
            throw new FleetRejectedException(HUB_NAME_EXISTS);
        }
        try {
            return FleetHubDto.from(hubRepository.saveAndFlush(new Hub(name, request.capacity(), latitude, longitude)));
        } catch (DataIntegrityViolationException e) {
            // two operators registered the same name at the same time: the unique constraint decided
            throw new FleetRejectedException(HUB_NAME_EXISTS);
        }
    }

    /**
     * The whole fleet for the operator page (PDP-51): every state, retired included, ordered by hub then code.
     * {@code hubId} and {@code state} are optional filters (null: not applied).
     */
    @Transactional(readOnly = true)
    public List<FleetBikeDto> findFleet(Long hubId, BikeState state) {
        return bikeRepository.findFleet(hubId, state).stream().map(FleetBikeDto::from).toList();
    }

    /**
     * US-17 (R26): registers an e-bike at a hub. It is AVAILABLE, or CHARGING when its battery is below the
     * minimum. The code must be new and the hub must have a free dock.
     */
    @Transactional
    public FleetBikeDto register(RegisterBikeRequest request) {
        String code = request.code().trim();
        Hub hub = hubRepository.findById(request.hubId()).orElseThrow(() -> new HubNotFoundException(request.hubId()));
        if (bikeRepository.existsByCode(code)) {
            throw new FleetRejectedException(CODE_EXISTS);
        }
        if (!hasFreeDock(hub)) {
            throw new FleetRejectedException(HUB_FULL);
        }
        int battery = request.batteryLevel();
        BikeState state = battery < usageRules.minBatteryToUse() ? BikeState.CHARGING : BikeState.AVAILABLE;
        Bike bike = new Bike(code, request.type(), state, battery, hub);
        try {
            return FleetBikeDto.from(bikeRepository.saveAndFlush(bike));
        } catch (DataIntegrityViolationException e) {
            // two operators registered the same code at the same time: the unique index decided
            throw new FleetRejectedException(CODE_EXISTS);
        }
    }

    /** US-18 (R27): retires an e-bike that is AVAILABLE, CHARGING or MAINTENANCE; never a reserved or used one. */
    @Transactional
    public FleetBikeDto retire(Long id) {
        Bike bike = find(id);
        switch (bike.getState()) {
            case RESERVED -> throw new FleetRejectedException(RESERVED);
            case IN_USE -> throw new FleetRejectedException(IN_USE);
            case RETIRED -> throw new FleetRejectedException(ALREADY_RETIRED);
            default -> bike.retire();
        }
        return FleetBikeDto.from(bike);
    }

    /**
     * US-18 (R27): brings a retired e-bike back: AVAILABLE, or CHARGING below the minimum battery. It takes a dock
     * again, so the hub must have one free (an assumption of this story: the specification does not say it).
     * An e-bike retired while it had an open maintenance ticket goes back to MAINTENANCE instead (R19), so it is not
     * listed or booked until the ticket is closed.
     */
    @Transactional
    public FleetBikeDto reactivate(Long id) {
        Bike bike = find(id);
        if (bike.getState() != BikeState.RETIRED) {
            throw new FleetRejectedException(NOT_RETIRED);
        }
        if (!hasFreeDock(bike.getHub())) {
            throw new FleetRejectedException(HUB_FULL);
        }
        bike.reactivate(usageRules.minBatteryToUse());
        if (ticketRepository.existsByBikeIdAndStatus(bike.getId(), TicketStatus.OPEN)) {
            bike.startMaintenance();
        }
        return FleetBikeDto.from(bike);
    }

    /** False for a missing value or one outside the range (NaN too, because every comparison with it is false). */
    private static boolean isBetween(Double value, double min, double max) {
        return value != null && value >= min && value <= max;
    }

    private Bike find(Long id) {
        return bikeRepository.findById(id).orElseThrow(() -> new FleetBikeNotFoundException(id));
    }

    /** Free docks: capacity minus the e-bikes parked at the hub that are not RETIRED (R9, R26). */
    private boolean hasFreeDock(Hub hub) {
        return bikeRepository.countByHubIdAndStateNot(hub.getId(), BikeState.RETIRED) < hub.getCapacity();
    }
}
