-- PDP-459: every change of state of an e-bike, the base for availability and the KPIs (PDP-460).
CREATE TABLE bike_state_change (
    id         BIGSERIAL   PRIMARY KEY,
    -- e-bikes are retired, never deleted by the application; the cascade only matters for test clean-up
    bike_id    BIGINT      NOT NULL REFERENCES bike (id) ON DELETE CASCADE,
    -- null for the first record of an e-bike: its state when it was registered (or when this table was created)
    old_state  VARCHAR(20) CHECK (old_state IN ('AVAILABLE', 'RESERVED', 'IN_USE', 'CHARGING', 'MAINTENANCE', 'RETIRED')),
    new_state  VARCHAR(20) NOT NULL CHECK (new_state IN ('AVAILABLE', 'RESERVED', 'IN_USE', 'CHARGING', 'MAINTENANCE', 'RETIRED')),
    changed_at TIMESTAMPTZ NOT NULL,
    CHECK (old_state IS DISTINCT FROM new_state)
);

-- the KPIs read the history of each e-bike over a period
CREATE INDEX idx_bike_state_change_bike_time ON bike_state_change (bike_id, changed_at);
-- one starting point per e-bike
CREATE UNIQUE INDEX uq_bike_state_change_first ON bike_state_change (bike_id) WHERE old_state IS NULL;

-- the current state of the existing e-bikes is their starting point
INSERT INTO bike_state_change (bike_id, old_state, new_state, changed_at)
SELECT id, NULL, state, now() FROM bike;
