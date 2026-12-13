package tqs.ua.pedalpoint.backend.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import tqs.ua.pedalpoint.backend.payment.ChargeService.HeldDeposit;
import tqs.ua.pedalpoint.backend.payment.ChargeService.Overtime;
import tqs.ua.pedalpoint.backend.payment.PaymentGateway.GatewayResult;

/** Unit test of the deposit (US-39, R15) and the overtime (US-12, R12), with the gateway mocked. */
@ExtendWith(MockitoExtension.class)
class ChargeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T09:55:00Z");
    private static final String TIAGO = "tiago@ua.pt";
    private static final BigDecimal DEPOSIT = new BigDecimal("20.00");

    @Mock
    private ChargeRepository chargeRepository;

    @Mock
    private FailedChargeRecorder failedCharges;

    @Mock
    private PaymentGateway gateway;

    private ChargeService service;

    @BeforeEach
    void setUp() {
        PaymentProperties properties = new PaymentProperties(DEPOSIT, 45, new BigDecimal("0.10"));
        service = new ChargeService(chargeRepository, failedCharges, gateway, properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(chargeRepository.save(any(Charge.class))).thenAnswer(call -> call.getArgument(0));
        lenient().when(gateway.release(anyString())).thenAnswer(call -> GatewayResult.approvedWith(call.getArgument(0)));
    }

    @AfterEach
    void noTransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    // --- deposit ---

    @Requirement("PDP-63")
    @Test
    void theDepositIsHeldForTheUnlockAndRecordedWithItsTrip() {
        when(gateway.hold(TIAGO, DEPOSIT, "Deposit for unlocking EB-001"))
                .thenReturn(GatewayResult.approvedWith("sim_1"));

        HeldDeposit held = service.holdDeposit(TIAGO, "EB-001").orElseThrow();
        verify(chargeRepository, never()).save(any());
        service.recordDeposit(10L, held);

        Charge charge = saved();
        assertThat(charge.getType()).isEqualTo(ChargeType.DEPOSIT);
        assertThat(charge.getStatus()).isEqualTo(ChargeStatus.HELD);
        assertThat(charge.getAmount()).isEqualByComparingTo("20.00");
        assertThat(charge.getTripId()).isEqualTo(10L);
        assertThat(charge.getUserEmail()).isEqualTo(TIAGO);
        assertThat(charge.getGatewayReference()).isEqualTo("sim_1");
        assertThat(charge.getCreatedAt()).isEqualTo(NOW);
        verify(failedCharges, never()).record(any());
    }

    @Requirement("PDP-63")
    @Test
    void aRefusedDepositIsRecordedApartAndReported() {
        when(gateway.hold(anyString(), any(), anyString())).thenReturn(GatewayResult.declined());

        assertThat(service.holdDeposit(TIAGO, "EB-001")).isEmpty();

        ArgumentCaptor<Charge> failed = ArgumentCaptor.forClass(Charge.class);
        verify(failedCharges).record(failed.capture());
        assertThat(failed.getValue().getStatus()).isEqualTo(ChargeStatus.FAILED);
        assertThat(failed.getValue().getTripId()).as("the trip does not start").isNull();
        assertThat(failed.getValue().getGatewayReference()).isNull();
        verify(chargeRepository, never()).save(any());
    }

    @Requirement("PDP-470")
    @Test
    void aDepositOfAnUnlockThatFailedIsReleasedAndRecordedWithoutATrip() {
        service.cancelDeposit(new HeldDeposit(TIAGO, DEPOSIT, "sim_1", NOW.minusSeconds(5)));

        verify(gateway).release("sim_1");
        Charge charge = saved();
        assertThat(charge.getStatus()).isEqualTo(ChargeStatus.RELEASED);
        assertThat(charge.getReleasedAt()).isEqualTo(NOW);
        assertThat(charge.getTripId()).isNull();
        assertThat(charge.getGatewayReference()).isEqualTo("sim_1");
    }

    @Requirement("PDP-470")
    @Test
    void aDepositTheGatewayDoesNotGiveBackAfterAFailedUnlockIsRecordedAsHeld() {
        when(gateway.release("sim_1")).thenReturn(GatewayResult.declined());

        service.cancelDeposit(new HeldDeposit(TIAGO, DEPOSIT, "sim_1", NOW.minusSeconds(5)));

        Charge charge = saved();
        assertThat(charge.getStatus()).isEqualTo(ChargeStatus.HELD);
        assertThat(charge.getReleasedAt()).isNull();
    }

    // --- settle ---

    @Requirement("PDP-63")
    @Test
    void theOvertimeIsTheMinutesOverTheIncludedTimeAndTheirCost() {
        assertThat(service.overtimeOf(Duration.ofMinutes(55))).isEqualTo(new Overtime(10, new BigDecimal("1.00")));
        assertThat(service.overtimeOf(Duration.ofMinutes(45))).isEqualTo(new Overtime(0, new BigDecimal("0.00")));
    }

    @Requirement("PDP-63")
    @Test
    void endingATripChargesTheOvertimeAndReleasesTheDeposit() {
        Charge deposit = heldDeposit();
        when(gateway.charge(TIAGO, new BigDecimal("1.00"), "10 overtime minutes of trip 10"))
                .thenReturn(GatewayResult.approvedWith("sim_2"));

        service.settle(TIAGO, 10L, new Overtime(10, new BigDecimal("1.00")));

        List<Charge> saved = allSaved();
        Charge charge = saved.get(0);
        assertThat(charge.getType()).isEqualTo(ChargeType.OVERTIME);
        assertThat(charge.getStatus()).isEqualTo(ChargeStatus.CHARGED);
        assertThat(charge.getOvertimeMinutes()).isEqualTo(10);
        assertThat(charge.getAmount()).isEqualByComparingTo("1.00");
        assertThat(charge.getGatewayReference()).isEqualTo("sim_2");
        verify(gateway).release("sim_1");
        assertThat(saved.get(1)).isSameAs(deposit);
        assertThat(deposit.getStatus()).isEqualTo(ChargeStatus.RELEASED);
        assertThat(deposit.getReleasedAt()).isEqualTo(NOW);
    }

    @Requirement("PDP-63")
    @Test
    void aTripWithinTheIncludedTimeHasNoOvertimeCharge() {
        service.settle(TIAGO, 10L, new Overtime(0, new BigDecimal("0.00")));

        verify(gateway, never()).charge(anyString(), any(), anyString());
        verify(chargeRepository, never()).save(any());
    }

    @Requirement("PDP-63")
    @Test
    void aRefusedOvertimeIsRecordedAsFailedAndTheDepositIsStillReleased() {
        Charge deposit = heldDeposit();
        when(gateway.charge(anyString(), any(), anyString())).thenReturn(GatewayResult.declined());

        service.settle(TIAGO, 10L, new Overtime(25, new BigDecimal("2.50")));

        Charge charge = allSaved().get(0);
        assertThat(charge.getStatus()).isEqualTo(ChargeStatus.FAILED);
        assertThat(charge.getGatewayReference()).isNull();
        assertThat(deposit.getStatus()).isEqualTo(ChargeStatus.RELEASED);
    }

    @Requirement("PDP-470")
    @Test
    void aDepositTheGatewayDoesNotReleaseStaysHeld() {
        Charge deposit = heldDeposit();
        when(gateway.release("sim_1")).thenReturn(GatewayResult.declined());

        service.settle(TIAGO, 10L, new Overtime(0, new BigDecimal("0.00")));

        verify(gateway).release("sim_1");
        assertThat(deposit.getStatus()).isEqualTo(ChargeStatus.HELD);
        assertThat(deposit.getReleasedAt()).isNull();
    }

    @Requirement("PDP-63")
    @Test
    void aTripWithoutAHeldDepositIsStillSettled() {
        service.settle(TIAGO, 10L, new Overtime(0, new BigDecimal("0.00")));

        verify(gateway, never()).release(anyString());
    }

    @Requirement("PDP-470")
    @Test
    void theGatewayIsNeverCalledInsideATransaction() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        Overtime overtime = new Overtime(10, new BigDecimal("1.00"));
        HeldDeposit held = new HeldDeposit(TIAGO, DEPOSIT, "sim_1", NOW);

        assertThatThrownBy(() -> service.holdDeposit(TIAGO, "EB-001")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.settle(TIAGO, 10L, overtime)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service.cancelDeposit(held)).isInstanceOf(IllegalStateException.class);
        verify(gateway, never()).hold(anyString(), any(), anyString());
        verify(gateway, never()).charge(anyString(), any(), anyString());
        verify(gateway, never()).release(anyString());
    }

    @Requirement("PDP-63")
    @Test
    void onlyAHeldDepositCanBeReleased() {
        Charge refused = Charge.deposit(TIAGO, null, DEPOSIT, null, NOW);

        assertThatThrownBy(() -> refused.release(NOW)).isInstanceOf(IllegalStateException.class);
    }

    // --- list ---

    @Requirement("PDP-63")
    @Test
    void myChargesComeFromMyEmailOnly() {
        Charge deposit = Charge.deposit(TIAGO, 10L, DEPOSIT, "sim_1", NOW);
        when(chargeRepository.findByUserEmailOrderByCreatedAtDescIdDesc(TIAGO)).thenReturn(List.of(deposit));

        List<ChargeDto> mine = service.mine(TIAGO);

        assertThat(mine).singleElement().satisfies(dto -> {
            assertThat(dto.type()).isEqualTo(ChargeType.DEPOSIT);
            assertThat(dto.status()).isEqualTo(ChargeStatus.HELD);
            assertThat(dto.tripId()).isEqualTo(10L);
            assertThat(dto.overtimeMinutes()).isNull();
        });
    }

    private Charge heldDeposit() {
        Charge deposit = Charge.deposit(TIAGO, 10L, DEPOSIT, "sim_1", NOW.minusSeconds(3300));
        when(chargeRepository.findByTripIdAndTypeAndStatus(10L, ChargeType.DEPOSIT, ChargeStatus.HELD))
                .thenReturn(Optional.of(deposit));
        return deposit;
    }

    private List<Charge> allSaved() {
        ArgumentCaptor<Charge> captor = ArgumentCaptor.forClass(Charge.class);
        verify(chargeRepository, atLeastOnce()).save(captor.capture());
        return captor.getAllValues();
    }

    private Charge saved() {
        ArgumentCaptor<Charge> captor = ArgumentCaptor.forClass(Charge.class);
        verify(chargeRepository).save(captor.capture());
        return captor.getValue();
    }
}
