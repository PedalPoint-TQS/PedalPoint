package tqs.ua.pedalpoint.simulator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

class DefaultFleetTest {

    private static final Path BACKEND_SEED = Path.of("../backend/src/main/resources/db/migration/V5__seed_bikes.sql");

    @Test
    void codesAreUnique() {
        assertThat(DefaultFleet.create()).extracting(SimulatedBike::code).doesNotHaveDuplicates();
    }

    /** The backend ignores telemetry of e-bikes it does not know, so the demo fleet must follow the seed data. */
    @Test
    void everyBikeExistsInTheBackendSeedData() throws IOException {
        assumeTrue(Files.exists(BACKEND_SEED), "the backend is not next to the simulator");
        String seed = Files.readString(BACKEND_SEED);

        for (SimulatedBike bike : DefaultFleet.create()) {
            assertThat(seed).contains("'" + bike.code() + "'").contains("'" + bike.hub() + "'");
        }
    }

    private static final Path BACKEND_DEMO = Path.of(
            "../backend/src/main/java/tqs/ua/pedalpoint/backend/demo/DemoDataService.java");

    @Test
    void demoFleetHasTheEBikesOfTheBackendDemoData() {
        List<SimulatedBike> fleet = DefaultFleet.createWithDemoData();

        assertThat(fleet).extracting(SimulatedBike::code).doesNotHaveDuplicates().hasSize(8 + 63)
                .contains("PP-E001", "PP-E101", "PP-C106", "PP-C160", "PP-E901", "PP-E903");
        assertThat(fleet).extracting(SimulatedBike::hub).containsOnly("Residências", "Biblioteca",
                "Departamento de Informática", "Pavilhão Multiusos", "Campus de Santiago");
        assertThat(fleet).allSatisfy(bike -> assertThat(bike.battery()).isBetween(0, 100));
    }

    /** The backend ignores the telemetry of hubs it does not know, and the quotas decide the e-bike codes. */
    @Test
    void demoFleetFollowsTheHubsAndQuotasOfTheBackendDemoData() throws IOException {
        assumeTrue(Files.exists(BACKEND_DEMO), "the backend is not next to the simulator");
        String source = Files.readString(BACKEND_DEMO);

        for (int i = 0; i < DefaultFleet.DEMO_HUBS.length; i++) {
            assertThat(source).contains(
                    "new FleetSeed(\"" + DefaultFleet.DEMO_HUBS[i] + "\", " + DefaultFleet.DEMO_BIKES_PER_HUB[i] + ")");
        }
    }
}
