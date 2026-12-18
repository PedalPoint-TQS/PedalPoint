# --- build stage ---
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
# tests run in CI, not in the image build
RUN mvn -B -q package -DskipTests

# --- runtime stage ---
FROM eclipse-temurin:21-jre
# patched OS packages: the base image can be behind the security updates of Ubuntu (Trivy scan in CI, PDP-56)
# Acquire::Retries: a mirror that fails for a moment must not fail the build (PDP-466)
ARG OS_PATCH_LEVEL=2026-12-18
RUN apt-get -o Acquire::Retries=5 update && apt-get -o Acquire::Retries=5 upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/*
# pebble, the Go service manager of the Ubuntu base image, is never run here (the entrypoint is java) and Trivy finds
# Go stdlib CVEs in it (CVE-2026-97044 and others, fixed in Go 1.27.5): remove it instead of ignoring the CVEs
RUN rm -f /usr/bin/pebble
WORKDIR /app
COPY --from=build /app/target/simulator.jar simulator.jar
ENTRYPOINT ["java", "-jar", "simulator.jar"]
