-- US-06 and US-07 (PDP-38): a trip from the unlock of an e-bike until it is locked at a hub.
CREATE TABLE trip (
    id           BIGSERIAL    PRIMARY KEY,
    user_email   VARCHAR(254) NOT NULL,
    bike_id      BIGINT       NOT NULL REFERENCES bike (id),
    start_hub_id BIGINT       NOT NULL REFERENCES hub (id),
    started_at   TIMESTAMPTZ  NOT NULL,
    end_hub_id   BIGINT       REFERENCES hub (id),
    ended_at     TIMESTAMPTZ,
    status       VARCHAR(20)  NOT NULL CHECK (status IN ('ACTIVE', 'ENDED')),
    -- an ended trip has an end hub and time; an active one has neither
    CHECK ((status = 'ENDED') = (ended_at IS NOT NULL AND end_hub_id IS NOT NULL)),
    CHECK (ended_at IS NULL OR ended_at >= started_at)
);

-- an e-bike is in at most one active trip
CREATE UNIQUE INDEX uq_trip_active_bike ON trip (bike_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_trip_user_status ON trip (user_email, status);
