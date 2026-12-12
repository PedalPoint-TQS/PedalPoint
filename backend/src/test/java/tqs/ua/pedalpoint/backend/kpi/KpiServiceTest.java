package tqs.ua.pedalpoint.backend.kpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeStateChangeRepository;
import tqs.ua.pedalpoint.backend.bike.BikeStatePoint;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;
import tqs.ua.pedalpoint.backend.ticket.MaintenanceTicket;
import tqs.ua.pedalpoint.backend.ticket.TicketRepository;
import tqs.ua.pedalpoint.backend.ticket.TicketSeverity;
import tqs.ua.pedalpoint.backend.ticket.TicketType;
import tqs.ua.pedalpoint.backend.trip.TripRepository;

/** Unit test of the period of the KPIs (US-33): its limits, the cut at the current time and the errors. */
@ExtendWith(MockitoExtension.class)
class KpiServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T09:00:00Z");
    private static final LocalDate DEC_1 = LocalDate.parse("2026-12-01");
    private static final LocalDate DEC_2 = LocalDate.parse("2026-12-02");

    @Mock
    private BikeStateChangeRepository stateChangeRepository;
    @Mock
    private TripRepository tripRepository;
    @Mock
    private TicketRepository ticketRepository;

    private final SlaProperties sla = new SlaProperties(new BigDecimal("0.9"));

    @Requirement("PDP-460")
    @Test
    void aPeriodInThePastGoesFromTheStartOfFromToTheEndOfTo() {
        Instant start = Instant.parse("2026-12-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-03T00:00:00Z");
        when(stateChangeRepository.findStatesDuring(start, end)).thenReturn(List.of(
                new BikeStatePoint(1L, BikeState.AVAILABLE, Instant.parse("2026-11-30T00:00:00Z")),
                new BikeStatePoint(1L, BikeState.IN_USE, Instant.parse("2026-12-02T12:00:00Z"))));
        when(tripRepository.findStartTimes(start, end)).thenReturn(List.of(Instant.parse("2026-12-02T08:00:00Z")));
        when(ticketRepository.findByClosedAtGreaterThanEqualAndClosedAtLessThan(start, end))
                .thenReturn(List.of(closedTicket("2026-12-01T09:00:00Z", Duration.ofHours(6))));

        KpiDto kpis = service(Clock.fixed(NOW, ZoneOffset.UTC)).kpis(DEC_1, DEC_2);

        assertThat(kpis.utilizationRate()).isEqualTo(new BigDecimal("0.250"));
        assertThat(kpis.availabilityRate()).isEqualTo(new BigDecimal("1.000"));
        assertThat(kpis.availabilityTarget()).isEqualTo(new BigDecimal("0.900"));
        assertThat(kpis.tripsPerDay()).containsExactly(new KpiDto.DayTrips(DEC_1, 0), new KpiDto.DayTrips(DEC_2, 1));
        assertThat(kpis.meanTimeToRepairHours()).isEqualTo(new BigDecimal("6.0"));
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodThatEndsInTheFutureIsCutAtTheCurrentTimeAndToday() {
        Instant now = Instant.parse("2026-12-02T12:00:00Z");
        Instant start = Instant.parse("2026-12-01T00:00:00Z");
        when(stateChangeRepository.findStatesDuring(start, now)).thenReturn(List.of(
                new BikeStatePoint(1L, BikeState.AVAILABLE, Instant.parse("2026-11-30T00:00:00Z")),
                new BikeStatePoint(1L, BikeState.IN_USE, Instant.parse("2026-12-02T06:00:00Z"))));

        KpiDto kpis = service(Clock.fixed(now, ZoneOffset.UTC)).kpis(DEC_1, LocalDate.parse("2026-12-05"));

        assertThat(kpis.utilizationRate()).isEqualTo(new BigDecimal("0.167"));
        assertThat(kpis.tripsPerDay()).extracting(KpiDto.DayTrips::date).containsExactly(DEC_1, DEC_2);
        verify(tripRepository).findStartTimes(start, now);
        verify(ticketRepository).findByClosedAtGreaterThanEqualAndClosedAtLessThan(start, now);
    }

    @Requirement("PDP-460")
    @Test
    void theDaysStartAtMidnightInTheZoneOfTheClock() {
        Clock lisbonSummer = Clock.fixed(Instant.parse("2026-08-01T09:00:00Z"), ZoneId.of("Europe/Lisbon"));

        service(lisbonSummer).kpis(LocalDate.parse("2026-07-01"), LocalDate.parse("2026-07-01"));

        // midnight in Lisbon in July is 23:00 UTC of the day before
        verify(stateChangeRepository).findStatesDuring(Instant.parse("2026-06-30T23:00:00Z"),
                Instant.parse("2026-07-01T23:00:00Z"));
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodWithoutDataHasNoRatesButListsItsDays() {
        KpiDto kpis = service(Clock.fixed(NOW, ZoneOffset.UTC)).kpis(DEC_1, DEC_2);

        assertThat(kpis.utilizationRate()).isNull();
        assertThat(kpis.availabilityRate()).isNull();
        assertThat(kpis.meanTimeToRepairHours()).isNull();
        assertThat(kpis.availabilityTarget()).isEqualTo(new BigDecimal("0.900"));
        assertThat(kpis.tripsPerDay()).containsExactly(new KpiDto.DayTrips(DEC_1, 0), new KpiDto.DayTrips(DEC_2, 0));
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodThatHasNotStartedHasNoDataAndNoDays() {
        KpiDto kpis = service(Clock.fixed(NOW, ZoneOffset.UTC))
                .kpis(LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-12"));

        assertThat(kpis.utilizationRate()).isNull();
        assertThat(kpis.tripsPerDay()).isEmpty();
        verifyNoInteractions(stateChangeRepository, tripRepository, ticketRepository);
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodThatStartsDaysAfterTodayHasNoDays() {
        KpiDto kpis = service(Clock.fixed(NOW, ZoneOffset.UTC))
                .kpis(LocalDate.parse("2026-12-20"), LocalDate.parse("2026-12-31"));

        assertThat(kpis.tripsPerDay()).isEmpty();
        assertThat(kpis.availabilityRate()).isNull();
    }

    @Requirement("PDP-460")
    @Test
    void anEndDateAfterTodayIsCutAtToday() {
        KpiDto kpis = service(Clock.fixed(NOW, ZoneOffset.UTC))
                .kpis(LocalDate.parse("2026-12-09"), LocalDate.parse("2027-06-30"));

        assertThat(kpis.tripsPerDay()).extracting(KpiDto.DayTrips::date)
                .containsExactly(LocalDate.parse("2026-12-09"), LocalDate.parse("2026-12-10"));
        verify(tripRepository).findStartTimes(Instant.parse("2026-12-09T00:00:00Z"), NOW);
    }

    @Requirement("PDP-460")
    @Test
    void theStartOfThePeriodCannotBeAfterItsEnd() {
        KpiService service = service(Clock.fixed(NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.kpis(DEC_2, DEC_1))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The start of the period cannot be after its end");
        verifyNoInteractions(stateChangeRepository, tripRepository, ticketRepository);
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodOf366DaysIsValidAnd367IsTooLong() {
        KpiService service = service(Clock.fixed(NOW, ZoneOffset.UTC));
        LocalDate to = LocalDate.parse("2026-12-10");

        assertThat(service.kpis(LocalDate.parse("2025-12-10"), to).tripsPerDay()).hasSize(366);
        assertThatThrownBy(() -> service.kpis(LocalDate.parse("2025-12-09"), to))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The period cannot be longer than 366 days");
    }

    @Requirement("PDP-460")
    @Test
    void theLimitAppliesToTheRequestedPeriodEvenWhenItEndsAfterToday() {
        KpiService service = service(Clock.fixed(NOW, ZoneOffset.UTC));

        // 367 days requested, although only 2 have passed; the extreme dates are rejected too, without overflow
        assertThatThrownBy(() -> service.kpis(LocalDate.parse("2026-12-09"), LocalDate.parse("2027-12-10")))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The period cannot be longer than 366 days");
        assertThatThrownBy(() -> service.kpis(LocalDate.MIN, LocalDate.MAX))
                .isInstanceOf(InvalidPeriodException.class)
                .hasMessage("The period cannot be longer than 366 days");
        verifyNoInteractions(stateChangeRepository, tripRepository, ticketRepository);
    }

    @Requirement("PDP-460")
    @Test
    void aPeriodOfOneDayIsValid() {
        when(tripRepository.findStartTimes(any(), any())).thenReturn(List.of());

        KpiDto kpis = service(Clock.fixed(NOW, ZoneOffset.UTC)).kpis(DEC_1, DEC_1);

        assertThat(kpis.tripsPerDay()).containsExactly(new KpiDto.DayTrips(DEC_1, 0));
    }

    private KpiService service(Clock clock) {
        return new KpiService(stateChangeRepository, tripRepository, ticketRepository, sla, clock);
    }

    private static MaintenanceTicket closedTicket(String openedAt, Duration repair) {
        Bike bike = new Bike("EB-001", BikeType.E_BIKE, BikeState.MAINTENANCE, 80, new Hub("Biblioteca", 10));
        Instant opened = Instant.parse(openedAt);
        MaintenanceTicket ticket = new MaintenanceTicket(bike, TicketType.REPAIR, TicketSeverity.NORMAL, null, opened,
                opened.plus(Duration.ofHours(72)));
        ticket.close(opened.plus(repair));
        return ticket;
    }
}
