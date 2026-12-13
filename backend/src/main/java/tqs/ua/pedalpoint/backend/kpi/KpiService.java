package tqs.ua.pedalpoint.backend.kpi;

import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tqs.ua.pedalpoint.backend.bike.BikeStateChangeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeStatePoint;
import tqs.ua.pedalpoint.backend.ticket.MaintenanceTicket;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.trip.TripRepository;

/**
 * US-33 (PDP-460): the business KPIs of a period for the university manager. The period goes from the start of
 * {@code from} to the end of {@code to} in the zone of the application clock, and is cut at the current time.
 */
@Service
@EnableConfigurationProperties(SlaProperties.class)
public class KpiService {

    static final String START_AFTER_END = "The start of the period cannot be after its end";
    /** Longest period, in days with both ends included: a leap year. It also bounds the list of trips per day. */
    static final int MAX_PERIOD_DAYS = 366;
    static final String PERIOD_TOO_LONG = "The period cannot be longer than " + MAX_PERIOD_DAYS + " days";

    private final BikeStateChangeRepository stateChangeRepository;
    private final TripRepository tripRepository;
    private final TicketRepository ticketRepository;
    private final SlaProperties slaProperties;
    private final Clock clock;

    public KpiService(BikeStateChangeRepository stateChangeRepository, TripRepository tripRepository,
            TicketRepository ticketRepository, SlaProperties slaProperties, Clock clock) {
        this.stateChangeRepository = stateChangeRepository;
        this.tripRepository = tripRepository;
        this.ticketRepository = ticketRepository;
        this.slaProperties = slaProperties;
        this.clock = clock;
    }

    /**
     * Utilization and availability from the state history (R21), trips started per day up to today, and the mean time
     * to repair of the tickets closed in the period. Without time in service (or without closed tickets) the rates (or
     * the mean time to repair) are null; the days are still listed with zero trips. The requested period has at most
     * {@value #MAX_PERIOD_DAYS} days.
     */
    @Transactional(readOnly = true)
    public KpiDto kpis(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw new InvalidPeriodException(START_AFTER_END);
        }
        // the period as requested, before it is cut at today
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_PERIOD_DAYS) {
            throw new InvalidPeriodException(PERIOD_TOO_LONG);
        }
        ZoneId zone = clock.getZone();
        Instant now = clock.instant();
        // a period that ends after today is cut at today first (so a far end date cannot overflow), then at now
        LocalDate today = LocalDate.ofInstant(now, zone);
        LocalDate lastDay = to.isAfter(today) ? today : to;
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = lastDay.plusDays(1).atStartOfDay(zone).toInstant();
        if (end.isAfter(now)) {
            end = now;
        }

        boolean periodStarted = end.isAfter(start);
        List<BikeStatePoint> states = periodStarted ? stateChangeRepository.findStatesDuring(start, end) : List.of();
        List<Instant> tripStarts = periodStarted ? tripRepository.findStartTimes(start, end) : List.of();
        List<Duration> repairTimes = periodStarted
                ? ticketRepository.findByClosedAtGreaterThanEqualAndClosedAtLessThan(start, end).stream()
                        .map(KpiService::repairTime).toList()
                : List.of();

        KpiCalculator.StateTotals totals = KpiCalculator.stateTotals(states, start, end);
        return new KpiDto(
                KpiCalculator.utilization(totals),
                KpiCalculator.availability(totals),
                slaProperties.availabilityTarget().setScale(3, RoundingMode.HALF_UP),
                KpiCalculator.tripsPerDay(tripStarts, from, lastDay, zone),
                KpiCalculator.meanHours(repairTimes));
    }

    private static Duration repairTime(MaintenanceTicket ticket) {
        return Duration.between(ticket.getOpenedAt(), ticket.getClosedAt());
    }
}
