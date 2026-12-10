package tqs.ua.pedalpoint.backend.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit test: no Spring context, no database. */
@ExtendWith(MockitoExtension.class)
class UsageRulesServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UsageRulesProperties CONFIGURED = new UsageRulesProperties(120, 7, 10, 20, 1);
    private static final UsageRuleValues NEW_RULES = new UsageRuleValues(90, 3, 5, 25, 2);

    @Mock
    private UsageRulesRepository repository;

    private UsageRulesService service;

    @BeforeEach
    void setUp() {
        service = new UsageRulesService(repository, CONFIGURED, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Requirement("PDP-39")
    @Test
    void current_withoutSavedRules_returnsTheConfiguredValues() {
        when(repository.findById(UsageRules.ID)).thenReturn(Optional.empty());

        assertThat(service.current()).isEqualTo(new UsageRuleValues(120, 7, 10, 20, 1));
    }

    @Requirement("PDP-39")
    @Test
    void current_withSavedRules_returnsTheSavedValues() {
        when(repository.findById(UsageRules.ID)).thenReturn(Optional.of(new UsageRules(NEW_RULES, NOW)));

        assertThat(service.current()).isEqualTo(NEW_RULES);
        assertThat(service.minBatteryToUse()).isEqualTo(25);
    }

    @Requirement("PDP-39")
    @Test
    void update_withoutSavedRules_savesTheNewRulesWithTheTimeOfTheChange() {
        when(repository.findById(UsageRules.ID)).thenReturn(Optional.empty());

        UsageRuleValues result = service.update(NEW_RULES);

        ArgumentCaptor<UsageRules> saved = ArgumentCaptor.forClass(UsageRules.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().values()).isEqualTo(NEW_RULES);
        assertThat(saved.getValue().getUpdatedAt()).isEqualTo(NOW);
        assertThat(result).isEqualTo(NEW_RULES);
    }

    @Requirement("PDP-39")
    @Test
    void update_withSavedRules_replacesThem() {
        UsageRules saved = new UsageRules(new UsageRuleValues(120, 7, 10, 20, 1), Instant.parse("2026-11-01T00:00:00Z"));
        when(repository.findById(UsageRules.ID)).thenReturn(Optional.of(saved));

        service.update(NEW_RULES);

        assertThat(saved.values()).isEqualTo(NEW_RULES);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
        verify(repository, never()).save(any());
    }

    static Stream<Arguments> invalidRules() {
        return Stream.of(
                Arguments.of(new UsageRuleValues(0, 7, 10, 20, 1), "maxTripDurationMinutes must be greater than 0"),
                Arguments.of(new UsageRuleValues(-10, 7, 10, 20, 1), "maxTripDurationMinutes must be greater than 0"),
                Arguments.of(new UsageRuleValues(120, 0, 10, 20, 1), "maxBookingAdvanceDays must be greater than 0"),
                Arguments.of(new UsageRuleValues(120, 7, 0, 20, 1), "bookingGraceMinutes must be greater than 0"),
                Arguments.of(new UsageRuleValues(120, 7, 10, -1, 1), "minBatteryToUse must be between 0 and 100"),
                Arguments.of(new UsageRuleValues(120, 7, 10, 101, 1), "minBatteryToUse must be between 0 and 100"),
                Arguments.of(new UsageRuleValues(120, 7, 10, 20, 0), "maxActiveBookings must be greater than 0"));
    }

    @Requirement("PDP-39")
    @ParameterizedTest
    @MethodSource("invalidRules")
    void update_withAnInvalidValue_isRejectedBeforeTouchingTheSavedRules(UsageRuleValues invalid, String message) {
        assertThatThrownBy(() -> service.update(invalid))
                .isInstanceOf(InvalidUsageRulesException.class)
                .hasMessage(message);
        verify(repository, never()).findById(any());
        verify(repository, never()).save(any());
    }

    static Stream<UsageRuleValues> limitValues() {
        return Stream.of(
                new UsageRuleValues(1, 1, 1, 0, 1),
                new UsageRuleValues(1, 1, 1, 100, 1));
    }

    @Requirement("PDP-39")
    @ParameterizedTest
    @MethodSource("limitValues")
    void update_withValuesAtTheLimits_isAccepted(UsageRuleValues atTheLimits) {
        when(repository.findById(UsageRules.ID)).thenReturn(Optional.empty());

        assertThat(service.update(atTheLimits)).isEqualTo(atTheLimits);
        verify(repository).save(any(UsageRules.class));
    }

    @Requirement("PDP-39")
    @Test
    void constructor_withInvalidConfiguration_failsAtStartup() {
        UsageRulesProperties invalid = new UsageRulesProperties(120, 7, 10, 150, 1);
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

        assertThatThrownBy(() -> new UsageRulesService(repository, invalid, clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("pedalpoint.rules")
                .hasMessageContaining("minBatteryToUse must be between 0 and 100");
    }
}
