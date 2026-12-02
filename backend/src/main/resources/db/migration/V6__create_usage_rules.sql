-- Rules of use set by the university manager (US-28, R28). One row at most (id = 1).
-- Without a row, the values from configuration (pedalpoint.rules) apply.
CREATE TABLE usage_rules (
    id                        INTEGER     PRIMARY KEY CHECK (id = 1),
    max_trip_duration_minutes INTEGER     NOT NULL CHECK (max_trip_duration_minutes > 0),
    max_booking_advance_days  INTEGER     NOT NULL CHECK (max_booking_advance_days > 0),
    booking_grace_minutes     INTEGER     NOT NULL CHECK (booking_grace_minutes > 0),
    min_battery_to_use        INTEGER     NOT NULL CHECK (min_battery_to_use BETWEEN 0 AND 100),
    max_active_bookings       INTEGER     NOT NULL CHECK (max_active_bookings > 0),
    updated_at                TIMESTAMPTZ NOT NULL
);
