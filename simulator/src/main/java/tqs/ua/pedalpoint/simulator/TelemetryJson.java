package tqs.ua.pedalpoint.simulator;

import java.time.Instant;

/**
 * The payload the backend reads: {@code {"battery":55,"hub":"Biblioteca","lock":"LOCKED","faultCode":null,
 * "sentAt":"2026-12-01T10:00:00Z"}}. {@code sentAt} is when the reading was emitted: the backend measures the telemetry
 * delay with it (PDP-465). Built by hand: five fields do not justify a JSON library in the simulator.
 */
public final class TelemetryJson {

    private TelemetryJson() {
    }

    /** The payload with the emission time. */
    public static String of(SimulatedBike bike, Instant sentAt) {
        String json = of(bike);
        return json.substring(0, json.length() - 1) + ",\"sentAt\":" + string(sentAt.toString()) + "}";
    }

    /** The payload without the emission time. */
    public static String of(SimulatedBike bike) {
        return "{\"battery\":" + bike.battery()
                + ",\"hub\":" + string(bike.hub())
                + ",\"lock\":" + string(bike.lock())
                + ",\"faultCode\":" + string(bike.faultCode()) + "}";
    }

    static String string(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
