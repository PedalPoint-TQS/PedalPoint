-- US-39 and US-12 (PDP-63): the deposit held for a trip and the overtime charged when it ends (R12, R15).
-- V10 is the maintenance tickets of PDP-62.
CREATE TABLE charge (
    id                BIGSERIAL     PRIMARY KEY,
    user_email        VARCHAR(254)  NOT NULL,
    -- null for a deposit that was refused: the trip did not start
    trip_id           BIGINT        REFERENCES trip (id),
    type              VARCHAR(20)   NOT NULL CHECK (type IN ('DEPOSIT', 'OVERTIME')),
    amount            NUMERIC(8, 2) NOT NULL CHECK (amount > 0),
    -- the minutes over the included time, for an overtime charge only
    overtime_minutes  INTEGER       CHECK (overtime_minutes > 0),
    status            VARCHAR(20)   NOT NULL CHECK (status IN ('HELD', 'RELEASED', 'CHARGED', 'FAILED')),
    -- reference of the payment gateway; null when the gateway refused the payment
    gateway_reference VARCHAR(100),
    created_at        TIMESTAMPTZ   NOT NULL,
    released_at       TIMESTAMPTZ,
    -- a deposit is held, released or refused; overtime is charged or refused
    CHECK ((type = 'DEPOSIT' AND status IN ('HELD', 'RELEASED', 'FAILED') AND overtime_minutes IS NULL)
        OR (type = 'OVERTIME' AND status IN ('CHARGED', 'FAILED') AND overtime_minutes IS NOT NULL)),
    CHECK ((status = 'RELEASED') = (released_at IS NOT NULL)),
    CHECK ((status = 'FAILED') = (gateway_reference IS NULL))
);

CREATE INDEX idx_charge_user ON charge (user_email, created_at);
CREATE INDEX idx_charge_trip ON charge (trip_id);

-- the overtime of an ended trip; both null while the trip is active
ALTER TABLE trip ADD COLUMN overtime_minutes INTEGER CHECK (overtime_minutes >= 0);
ALTER TABLE trip ADD COLUMN overtime_cost NUMERIC(8, 2) CHECK (overtime_cost >= 0);
ALTER TABLE trip ADD CHECK ((overtime_minutes IS NULL) = (overtime_cost IS NULL));
