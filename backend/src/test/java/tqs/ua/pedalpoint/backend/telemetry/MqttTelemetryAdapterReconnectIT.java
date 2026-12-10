package tqs.ua.pedalpoint.backend.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;

/**
 * The adapter against a Mosquitto broker that restarts: it must reconnect and subscribe again
 * (the clean session loses the subscription), without the application doing anything.
 */
@Testcontainers
class MqttTelemetryAdapterReconnectIT {

    // fixed host port, so that the broker comes back on the same address after the restart
    private static final int HOST_PORT = freePort();

    @Container
    static final GenericContainer<?> MOSQUITTO = new GenericContainer<>("eclipse-mosquitto:2.0.20")
            .withExposedPorts(1883)
            .withCreateContainerCmdModifier(cmd -> cmd.getHostConfig()
                    .withPortBindings(new PortBinding(Ports.Binding.bindPort(HOST_PORT), new ExposedPort(1883))))
            .withCopyToContainer(Transferable.of("listener 1883\nallow_anonymous true\n"),
                    "/mosquitto/config/mosquitto.conf")
            .waitingFor(Wait.forLogMessage(".*mosquitto version .* running.*", 1));

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Requirement("PDP-21")
    @Test
    void subscribesAgainAfterTheBrokerRestarts() throws Exception {
        String url = "tcp://" + MOSQUITTO.getHost() + ":" + HOST_PORT;
        List<TelemetryMessage> received = new CopyOnWriteArrayList<>();
        MqttTelemetryAdapter adapter = new MqttTelemetryAdapter(
                new MqttProperties(true, url, null, "backend-reconnect-it"), new TelemetryMessageParser());
        try {
            adapter.subscribe(received::add);
            publishOnce(url, "{\"battery\":11}");
            await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertThat(received).extracting(TelemetryMessage::battery).contains(11));

            MOSQUITTO.getDockerClient().restartContainerCmd(MOSQUITTO.getContainerId()).exec();

            // while the adapter is reconnecting, messages are lost (clean session), so keep publishing until one arrives
            await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofSeconds(2)).ignoreExceptions()
                    .untilAsserted(() -> {
                        publishOnce(url, "{\"battery\":33}");
                        assertThat(received).extracting(TelemetryMessage::battery).contains(33);
                    });
        } finally {
            adapter.close();
        }
    }

    private static void publishOnce(String url, String payload) throws MqttException {
        MqttClient publisher = new MqttClient(url, "publisher-reconnect-it", new MemoryPersistence());
        try {
            publisher.connect();
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(1);
            publisher.publish("pedalpoint/bikes/EB-001/telemetry", message);
            publisher.disconnect();
        } finally {
            publisher.close();
        }
    }
}
