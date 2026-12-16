-- PDP-476 (US-16, R29): hub names are unique ignoring case. FleetService checks it before saving, but two operators
-- who register "Biblioteca" and "biblioteca" at the same time both pass that check; this index makes the second fail.
CREATE UNIQUE INDEX uq_hub_name_lower ON hub (lower(name));
