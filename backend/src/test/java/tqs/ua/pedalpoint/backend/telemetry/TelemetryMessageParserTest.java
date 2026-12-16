package tqs.ua.pedalpoint.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TelemetryMessageParserTest {

    private static final String TOPIC = "pedalpoint/bikes/EB-001/telemetry";

    private final TelemetryMessageParser parser = new TelemetryMessageParser();

    private static byte[] json(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Requirement("PDP-21")
    @Test
    void parsesAFullMessageAndTakesTheCodeFromTheTopic() {
        TelemetryMessage message = parser.parse(TOPIC,
                json("{\"battery\":55,\"hub\":\"Biblioteca\",\"lock\":\"LOCKED\",\"faultCode\":\"E12\"}"));

        assertThat(message).isEqualTo(new TelemetryMessage("EB-001", 55, "Biblioteca", "LOCKED", "E12"));
    }

    @Requirement("PDP-465")
    @Test
    void readsTheEmissionTimeWhenThereIsOne() {
        TelemetryMessage message = parser.parse(TOPIC, json("{\"battery\":42,\"sentAt\":\"2026-12-01T10:00:00Z\"}"));

        assertThat(message.sentAt()).isEqualTo(java.time.Instant.parse("2026-12-01T10:00:00Z"));
    }

    @Requirement("PDP-465")
    @org.junit.jupiter.params.ParameterizedTest
    @ValueSource(strings = { "\"yesterday\"", "1764583200", "\"\"", "true", "{}" })
    void anInvalidEmissionTimeIsIgnoredAndTheRestOfTheReadingIsKept(String sentAt) {
        TelemetryMessage message = parser.parse(TOPIC, json(
                "{\"battery\":42,\"hub\":\"Biblioteca\",\"lock\":\"LOCKED\",\"faultCode\":\"E12\",\"sentAt\":" + sentAt + "}"));

        assertThat(message).isEqualTo(new TelemetryMessage("EB-001", 42, "Biblioteca", "LOCKED", "E12", null));
    }

    @Requirement("PDP-21")
    @Test
    void onlyTheBatteryIsRequired() {
        TelemetryMessage message = parser.parse(TOPIC, json("{\"battery\":42}"));

        assertThat(message).isEqualTo(new TelemetryMessage("EB-001", 42, null, null, null));
    }

    @Requirement("PDP-21")
    @Test
    void nullAndBlankTextFieldsMeanAbsent() {
        TelemetryMessage message = parser.parse(TOPIC,
                json("{\"battery\":10,\"hub\":null,\"lock\":\"  \",\"faultCode\":\"\"}"));

        assertThat(message).isEqualTo(new TelemetryMessage("EB-001", 10, null, null, null));
    }

    @Requirement("PDP-21")
    @ParameterizedTest
    @ValueSource(ints = { 0, 100 })
    void acceptsTheBatteryLimits(int battery) {
        assertThat(parser.parse(TOPIC, json("{\"battery\":" + battery + "}")).battery()).isEqualTo(battery);
    }

    @Requirement("PDP-21")
    @ParameterizedTest
    @ValueSource(strings = { "{\"battery\":-1}", "{\"battery\":101}", "{\"battery\":50.5}", "{\"battery\":\"50\"}",
            "{\"battery\":null}", "{\"battery\":99999999999}", "{\"hub\":\"Biblioteca\"}" })
    void rejectsAMissingOrOutOfRangeBattery(String payload) {
        assertThatThrownBy(() -> parser.parse(TOPIC, json(payload))).isInstanceOf(InvalidTelemetryException.class);
    }

    @Requirement("PDP-21")
    @ParameterizedTest
    @ValueSource(strings = { "not json", "", "[1,2]", "42", "{\"battery\":" })
    void rejectsAPayloadThatIsNotAJsonObject(String payload) {
        assertThatThrownBy(() -> parser.parse(TOPIC, json(payload))).isInstanceOf(InvalidTelemetryException.class);
    }

    @Requirement("PDP-21")
    @Test
    void rejectsATextFieldThatIsNotText() {
        assertThatThrownBy(() -> parser.parse(TOPIC, json("{\"battery\":10,\"hub\":5}")))
                .isInstanceOf(InvalidTelemetryException.class).hasMessageContaining("hub");
    }

    @Requirement("PDP-21")
    @ParameterizedTest
    @ValueSource(strings = { "pedalpoint/bikes//telemetry", "pedalpoint/bikes/telemetry", "other/bikes/EB-001/telemetry",
            "pedalpoint/bikes/EB-001/status", "pedalpoint/bikes/EB/001/telemetry" })
    void rejectsAnUnexpectedTopic(String topic) {
        assertThatThrownBy(() -> parser.parse(topic, json("{\"battery\":10}")))
                .isInstanceOf(InvalidTelemetryException.class).hasMessageContaining("topic");
    }
}
