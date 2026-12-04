-- US-05 (PDP-41): a booking of an e-bike type at a hub for a period (R4-R7).
-- An e-bike is assigned 10 minutes before the start; until then assigned_bike_id is null.
CREATE TABLE booking (
    id               BIGSERIAL    PRIMARY KEY,
    user_email       VARCHAR(254) NOT NULL,
    hub_id           BIGINT       NOT NULL REFERENCES hub (id),
    bike_type        VARCHAR(20)  NOT NULL CHECK (bike_type IN ('E_BIKE', 'CARGO_E_BIKE')),
    start_at         TIMESTAMPTZ  NOT NULL,
    end_at           TIMESTAMPTZ  NOT NULL,
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('CONFIRMED', 'PICKED_UP', 'EXPIRED', 'CANCELLED')),
    assigned_bike_id BIGINT       REFERENCES bike (id),
    created_at       TIMESTAMPTZ  NOT NULL,
    CHECK (end_at > start_at)
);

-- an e-bike is assigned to at most one confirmed booking
CREATE UNIQUE INDEX uq_booking_confirmed_bike ON booking (assigned_bike_id) WHERE status = 'CONFIRMED';
CREATE INDEX idx_booking_hub_type_status ON booking (hub_id, bike_type, status);
CREATE INDEX idx_booking_user_status ON booking (user_email, status);
