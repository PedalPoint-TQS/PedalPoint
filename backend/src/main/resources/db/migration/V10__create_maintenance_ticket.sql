-- US-25, US-26, US-27 (PDP-62): maintenance tickets with an SLA deadline (R18-R20, R30).
-- The technician is kept by email, like the user of a booking; null until the ticket is assigned.
CREATE TABLE maintenance_ticket (
    id               BIGSERIAL    PRIMARY KEY,
    bike_id          BIGINT       NOT NULL REFERENCES bike (id),
    type             VARCHAR(20)  NOT NULL CHECK (type IN ('REPAIR', 'BATTERY_SWAP')),
    severity         VARCHAR(20)  NOT NULL CHECK (severity IN ('CRITICAL', 'NORMAL')),
    description      VARCHAR(500),
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    opened_at        TIMESTAMPTZ  NOT NULL,
    sla_deadline     TIMESTAMPTZ  NOT NULL,
    technician_email VARCHAR(254),
    closed_at        TIMESTAMPTZ,
    sla_breached     BOOLEAN      NOT NULL DEFAULT FALSE,
    CHECK (sla_deadline > opened_at),
    CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL))
);

CREATE INDEX idx_ticket_bike_status ON maintenance_ticket (bike_id, status);
CREATE INDEX idx_ticket_technician_status ON maintenance_ticket (technician_email, status);
