-- PDP-470: optimistic locking of the e-bike (@Version on Bike). Two transactions that change the same e-bike at the
-- same time (an unlock, the end of a trip, a telemetry reading) no longer overwrite each other: the second one fails.
ALTER TABLE bike ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
