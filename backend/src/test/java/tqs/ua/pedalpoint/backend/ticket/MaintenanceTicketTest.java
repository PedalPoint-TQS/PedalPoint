package tqs.ua.pedalpoint.backend.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tqs.ua.pedalpoint.backend.bike.Bike;
import tqs.ua.pedalpoint.backend.bike.BikeState;
import tqs.ua.pedalpoint.backend.bike.BikeType;
import tqs.ua.pedalpoint.backend.hub.Hub;

/** Unit test of the SLA marks of a ticket (US-26, US-27, R20). */
class MaintenanceTicketTest {

    private static final Instant OPENED = Instant.parse("2026-12-07T09:00:00Z");
    private static final Instant DEADLINE = OPENED.plus(Duration.ofHours(24));

    private MaintenanceTicket ticket() {
        Bike bike = new Bike("EB-003", BikeType.E_BIKE, BikeState.MAINTENANCE, 80, new Hub("Biblioteca", 8));
        return new MaintenanceTicket(bike, TicketType.REPAIR, TicketSeverity.CRITICAL, null, OPENED, DEADLINE);
    }

    @Requirement("PDP-62")
    @Test
    void aNewTicketIsOpenAndNotAssigned() {
        MaintenanceTicket ticket = ticket();

        assertThat(ticket.isOpen()).isTrue();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.getTechnicianEmail()).isNull();
        assertThat(ticket.getClosedAt()).isNull();
        assertThat(ticket.isSlaBreached()).isFalse();
    }

    @Requirement("PDP-62")
    @ParameterizedTest(name = "{0} minutes after the deadline: out of SLA = {1}")
    @CsvSource({ "-1, false", "0, false", "1, true" })
    void anOpenTicketIsOutOfTheSlaOnlyAfterItsDeadline(long minutesAfterDeadline, boolean outOfSla) {
        assertThat(ticket().isOutOfSla(DEADLINE.plus(Duration.ofMinutes(minutesAfterDeadline)))).isEqualTo(outOfSla);
    }

    @Requirement("PDP-62")
    @ParameterizedTest(name = "closed {0} minutes after the deadline: breach = {1}")
    @CsvSource({ "-60, false", "0, false", "1, true" })
    void aTicketClosedAfterItsDeadlineIsAnSlaBreach(long minutesAfterDeadline, boolean breached) {
        MaintenanceTicket ticket = ticket();
        Instant closedAt = DEADLINE.plus(Duration.ofMinutes(minutesAfterDeadline));

        ticket.close(closedAt);

        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(ticket.getClosedAt()).isEqualTo(closedAt);
        assertThat(ticket.isSlaBreached()).isEqualTo(breached);
    }

    @Requirement("PDP-62")
    @Test
    void aClosedTicketKeepsItsSlaMarkWhateverTheTimeIsNow() {
        MaintenanceTicket onTime = ticket();
        onTime.close(DEADLINE);
        MaintenanceTicket late = ticket();
        late.close(DEADLINE.plusSeconds(60));

        Instant muchLater = DEADLINE.plus(Duration.ofDays(30));
        assertThat(onTime.isOutOfSla(muchLater)).isFalse();
        assertThat(late.isOutOfSla(OPENED)).isTrue();
    }

    @Requirement("PDP-62")
    @Test
    void aTicketIsAssignedToATechnicianIgnoringCase() {
        MaintenanceTicket ticket = ticket();

        ticket.assignTo("sofia@ua.pt");

        assertThat(ticket.isAssignedTo("SOFIA@ua.pt")).isTrue();
        assertThat(ticket.isAssignedTo("joao@ua.pt")).isFalse();
        assertThat(ticket().isAssignedTo("sofia@ua.pt")).as("not assigned yet").isFalse();
    }

    @Requirement("PDP-62")
    @Test
    void aClosedTicketCannotBeClosedOrAssignedAgain() {
        MaintenanceTicket ticket = ticket();
        ticket.close(OPENED.plusSeconds(60));

        assertThatThrownBy(() -> ticket.close(OPENED.plusSeconds(120))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ticket.assignTo("sofia@ua.pt")).isInstanceOf(IllegalStateException.class);
        assertThat(ticket.getClosedAt()).isEqualTo(OPENED.plusSeconds(60));
    }
}
