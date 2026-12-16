-- PDP-475 (US-28, R28): a change of the rules applies only to the bookings created after it. Each booking keeps the
-- grace period (minutes to pick up the e-bike after the start) that was in force when it was created.
-- Bookings that already exist get 10 minutes, the initial value of the specification.
ALTER TABLE booking ADD COLUMN grace_minutes INTEGER NOT NULL DEFAULT 10 CHECK (grace_minutes > 0);
