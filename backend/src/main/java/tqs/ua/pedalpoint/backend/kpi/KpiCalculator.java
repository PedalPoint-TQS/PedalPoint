package tqs.ua.pedalpoint.backend.kpi;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeStatePoint;

/** The calculations of the KPIs (US-33), without I/O. Rounding is HALF_UP. */
final class KpiCalculator {

    /** Time of the fleet in service (not RETIRED), IN_USE and in MAINTENANCE during a period, in milliseconds. */
    record StateTotals(long inServiceMillis, long inUseMillis, long maintenanceMillis) {
    }

    private KpiCalculator() {
    }

    /**
     * Adds up how long the e-bikes stayed in each state during [start, end). {@code points} are ordered by e-bike and
     * time (as {@code BikeStateChangeRepository.findStatesDuring} returns them): each state lasts until the next point
     * of the same e-bike, or until {@code end}; a point before {@code start} only counts from {@code start}. An e-bike
     * without a point before {@code start} (registered during the period) counts from its first point.
     */
    static StateTotals stateTotals(List<BikeStatePoint> points, Instant start, Instant end) {
        long inService = 0;
        long inUse = 0;
        long maintenance = 0;
        for (int i = 0; i < points.size(); i++) {
            BikeStatePoint point = points.get(i);
            boolean nextIsSameBike = i + 1 < points.size() && points.get(i + 1).bikeId().equals(point.bikeId());
            Instant until = latest(start, earliest(end, nextIsSameBike ? points.get(i + 1).at() : end));
            Instant from = latest(start, point.at());
            long millis = Duration.between(from, until).toMillis();
            if (millis <= 0 || point.state() == BikeState.RETIRED) {
                continue;
            }
            inService += millis;
            if (point.state() == BikeState.IN_USE) {
                inUse += millis;
            } else if (point.state() == BikeState.MAINTENANCE) {
                maintenance += millis;
            }
        }
        return new StateTotals(inService, inUse, maintenance);
    }

    /** Time IN_USE over the time in service, 3 decimals; null without time in service. */
    static BigDecimal utilization(StateTotals totals) {
        return ratio(totals.inUseMillis(), totals.inServiceMillis());
    }

    /** Time in service not in MAINTENANCE over the time in service, 3 decimals; null without time in service (R21). */
    static BigDecimal availability(StateTotals totals) {
        return ratio(totals.inServiceMillis() - totals.maintenanceMillis(), totals.inServiceMillis());
    }

    /**
     * Trips started on each day from {@code first} to {@code last} (in {@code zone}), days without trips included;
     * no days when {@code last} is before {@code first} (a period that starts after today).
     */
    static List<KpiDto.DayTrips> tripsPerDay(List<Instant> startTimes, LocalDate first, LocalDate last, ZoneId zone) {
        if (last.isBefore(first)) {
            return List.of();
        }
        Map<LocalDate, Long> perDay = startTimes.stream()
                .collect(Collectors.groupingBy(at -> LocalDate.ofInstant(at, zone), Collectors.counting()));
        return first.datesUntil(last.plusDays(1))
                .map(day -> new KpiDto.DayTrips(day, perDay.getOrDefault(day, 0L)))
                .toList();
    }

    /** Mean of the repair times in hours, 1 decimal; null without repairs. */
    static BigDecimal meanHours(List<Duration> repairTimes) {
        if (repairTimes.isEmpty()) {
            return null;
        }
        long totalMillis = repairTimes.stream().mapToLong(Duration::toMillis).sum();
        return BigDecimal.valueOf(totalMillis)
                .divide(BigDecimal.valueOf(repairTimes.size() * Duration.ofHours(1).toMillis()), 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal ratio(long part, long whole) {
        if (whole == 0) {
            return null;
        }
        return BigDecimal.valueOf(part).divide(BigDecimal.valueOf(whole), 3, RoundingMode.HALF_UP);
    }

    private static Instant earliest(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static Instant latest(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }
}
