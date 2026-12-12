package tqs.ua.pedalpoint.backend.kpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;

import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeStatePoint;
import tqs.ua.pedalpoint.backend.kpi.KpiCalculator.StateTotals;

/** Unit test of the KPI calculations (US-33, R21): durations per state, rates, trips per day and mean time to repair. */
class KpiCalculatorTest {

    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-12-03T00:00:00Z");
    private static final long HOUR = Duration.ofHours(1).toMillis();

    @Requirement("PDP-460")
    @Test
    void aStateFromBeforeThePeriodCountsFromItsStartAndTheLastStateUntilItsEnd() {
        StateTotals totals = KpiCalculator.stateTotals(List.of(
                point(1, BikeState.AVAILABLE, "2026-11-20T08:00:00Z"),
                point(1, BikeState.IN_USE, "2026-12-02T18:00:00Z")), START, END);

        assertThat(totals).isEqualTo(new StateTotals(48 * HOUR, 6 * HOUR, 0));
    }

    @Requirement("PDP-460")
    @Test
    void anEBikeRegisteredDuringThePeriodCountsFromItsFirstRecordAndARetiredOneStopsCounting() {
        StateTotals totals = KpiCalculator.stateTotals(List.of(
                point(1, BikeState.AVAILABLE, "2026-11-30T08:00:00Z"),
                point(1, BikeState.MAINTENANCE, "2026-12-02T08:00:00Z"),
                point(1, BikeState.AVAILABLE, "2026-12-02T20:00:00Z"),
                point(2, BikeState.AVAILABLE, "2026-12-02T00:00:00Z"),
                point(2, BikeState.IN_USE, "2026-12-02T06:00:00Z"),
                point(2, BikeState.AVAILABLE, "2026-12-02T09:00:00Z"),
                point(2, BikeState.RETIRED, "2026-12-02T12:00:00Z")), START, END);

        assertThat(totals).isEqualTo(new StateTotals(60 * HOUR, 3 * HOUR, 12 * HOUR));
    }

    @Requirement("PDP-460")
    @Test
    void reservedAndChargingAreInServiceAndAvailable() {
        StateTotals totals = KpiCalculator.stateTotals(List.of(
                point(1, BikeState.RESERVED, "2026-12-01T00:00:00Z"),
                point(1, BikeState.CHARGING, "2026-12-02T00:00:00Z")), START, END);

        assertThat(totals).isEqualTo(new StateTotals(48 * HOUR, 0, 0));
        assertThat(KpiCalculator.availability(totals)).isEqualByComparingTo("1.000");
    }

    @Requirement("PDP-460")
    @Test
    void anEBikeRetiredDuringTheWholePeriodHasNoTimeInService() {
        StateTotals totals = KpiCalculator.stateTotals(List.of(
                point(1, BikeState.RETIRED, "2026-11-01T00:00:00Z")), START, END);

        assertThat(totals).isEqualTo(new StateTotals(0, 0, 0));
        assertThat(KpiCalculator.utilization(totals)).isNull();
        assertThat(KpiCalculator.availability(totals)).isNull();
    }

    @Requirement("PDP-460")
    @Test
    void ratesHaveThreeDecimalsRoundedHalfUp() {
        // 7/60 = 0.11666...; 1/16 = 0.0625 is a tie: half up gives 0.063 (half even would give 0.062)
        assertThat(KpiCalculator.utilization(new StateTotals(60 * HOUR, 7 * HOUR, 0))).isEqualTo(new BigDecimal("0.117"));
        assertThat(KpiCalculator.utilization(new StateTotals(16 * HOUR, HOUR, 0))).isEqualTo(new BigDecimal("0.063"));
        assertThat(KpiCalculator.availability(new StateTotals(60 * HOUR, 0, 12 * HOUR))).isEqualTo(new BigDecimal("0.800"));
    }

    @Requirement("PDP-460")
    @Test
    void tripsPerDayListEveryDayOfThePeriodWithZeroForDaysWithoutTrips() {
        List<KpiDto.DayTrips> days = KpiCalculator.tripsPerDay(List.of(
                Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-01T23:59:59Z"),
                Instant.parse("2026-12-03T12:00:00Z")),
                LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-03"), ZoneOffset.UTC);

        assertThat(days).extracting(KpiDto.DayTrips::date, KpiDto.DayTrips::count).containsExactly(
                tuple(LocalDate.parse("2026-12-01"), 2L),
                tuple(LocalDate.parse("2026-12-02"), 0L),
                tuple(LocalDate.parse("2026-12-03"), 1L));
    }

    @Requirement("PDP-460")
    @Test
    void tripsAreCountedOnTheirDayInTheZoneOfTheClock() {
        // 23:30 UTC on 1 July is 00:30 on 2 July in Lisbon (summer time)
        List<KpiDto.DayTrips> days = KpiCalculator.tripsPerDay(List.of(Instant.parse("2026-07-01T23:30:00Z")),
                LocalDate.parse("2026-07-01"), LocalDate.parse("2026-07-02"), ZoneId.of("Europe/Lisbon"));

        assertThat(days).extracting(KpiDto.DayTrips::count).containsExactly(0L, 1L);
    }

    @Requirement("PDP-460")
    @Test
    void theMeanTimeToRepairHasOneDecimalRoundedHalfUp() {
        assertThat(KpiCalculator.meanHours(List.of(Duration.ofHours(6), Duration.ofHours(36), Duration.ofMinutes(30))))
                .isEqualTo(new BigDecimal("14.2"));
        // 2.25 h is a tie: half up gives 2.3
        assertThat(KpiCalculator.meanHours(List.of(Duration.ofHours(3), Duration.ofMinutes(90))))
                .isEqualTo(new BigDecimal("2.3"));
    }

    @Requirement("PDP-460")
    @Test
    void withoutClosedTicketsThereIsNoMeanTimeToRepair() {
        assertThat(KpiCalculator.meanHours(List.of())).isNull();
    }

    private static BikeStatePoint point(long bikeId, BikeState state, String at) {
        return new BikeStatePoint(bikeId, state, Instant.parse(at));
    }
}
