-- HIS-297 (owner, 2026-12-24): the last event of the line an event's branch discarded, and the open undo request that went with
-- that line (HIS-210). When its author undoes that answer and nothing else happened, the line stands again as it was, the
-- request with it. Additive: a branch made before this has none and its line stays away.
ALTER TABLE engine_event ADD COLUMN discarded_line uuid, ADD COLUMN discarded_request text;
