-- Replays of finished matches (owner, 2026-11-29, feature P). Additive: no game, play or record is deleted or changed here;
-- matches finished before this have no replay.
-- match_replay: one row per finished match (a match_record whose result became final) while it is among the last 20
-- finished matches of either of its players (MatchReplays.KEPT). Written in the transaction that makes the result final,
-- with a copy of the play's main line (replay_event) and its checkpoints (replay_checkpoint), so it outlives its game's
-- deletion by hand or by the cleanup (LOB-133) as the records do. No foreign key to game or game_play.
-- play is the play as it started (the PlayState: its ids, containers, players and card data), definitions the engine's
-- card definitions as engine_play stores them, root_id the state before the first event (its checkpoint below), head_id
-- the main line's last event. Replays follow the live games' stored forms: a migration that wipes or invalidates games
-- deletes these too (SYS-026: a state is a checkpoint and at most 63 events after it, never a replay from the root).
CREATE TABLE match_replay (
    match_id uuid PRIMARY KEY REFERENCES match_record(id),
    play_id uuid NOT NULL UNIQUE,
    inviter_id uuid NOT NULL REFERENCES account(id),
    recipient_id uuid NOT NULL REFERENCES account(id),
    ended_at timestamptz NOT NULL,
    root_id uuid NOT NULL,
    head_id uuid NOT NULL,
    head_depth integer NOT NULL,
    definitions text NOT NULL,
    play text NOT NULL
);
CREATE INDEX match_replay_inviter ON match_replay (inviter_id, ended_at);
CREATE INDEX match_replay_recipient ON match_replay (recipient_id, ended_at);

-- replay_event: the main line's events in order (depth 1 is the game's first event), bodies as engine_event stores them.
CREATE TABLE replay_event (
    match_id uuid NOT NULL REFERENCES match_replay(match_id) ON DELETE CASCADE,
    depth integer NOT NULL CHECK (depth > 0),
    id uuid NOT NULL,
    parent_id uuid NOT NULL,
    author_id uuid NOT NULL,
    body text NOT NULL,
    PRIMARY KEY (match_id, depth),
    UNIQUE (match_id, id)
);

-- replay_checkpoint: the whole state at the root (depth 0) and at the main line's events whose depth is a multiple of the
-- checkpoint interval, as engine_checkpoint stores them.
CREATE TABLE replay_checkpoint (
    match_id uuid NOT NULL REFERENCES match_replay(match_id) ON DELETE CASCADE,
    event_id uuid NOT NULL,
    depth integer NOT NULL,
    state text NOT NULL,
    PRIMARY KEY (match_id, event_id)
);
