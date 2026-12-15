-- LOB-288 (owner, 2026-12-14): pod_deck_colours keeps, per submitted pod deck, how many of the member's drafted cards (their
-- whole pool) of each colour group went to Main and how many didn't (Side and Maybe), for Stats' draft colours. One row per
-- member and draft attempt, written with the submit. No foreign key to pod: a row outlives its pod's deletion, by hand or by
-- the cleanup (LOB-182). main and side hold seven counts each, in DraftColours' order: white, blue, black, red, green,
-- multicolour (two or more colours), colourless. mode is the pod's draft mode (null: not known); members the pod's members'
-- account ids then.
CREATE TABLE pod_deck_colours (
    account_id uuid NOT NULL REFERENCES account(id),
    draft_attempt_id uuid NOT NULL,
    pod_id uuid NOT NULL,
    mode text,
    submitted_at timestamptz NOT NULL,
    members uuid[] NOT NULL,
    main integer[] NOT NULL CHECK (cardinality(main) = 7),
    side integer[] NOT NULL CHECK (cardinality(side) = 7),
    PRIMARY KEY (account_id, draft_attempt_id)
);
CREATE INDEX pod_deck_colours_account ON pod_deck_colours (account_id, submitted_at);

-- A card's group as DraftColours.group gives it (1 white … 5 green, 6 multicolour, 7 colourless): the colour letters of its front
-- face's mana cost and colour indicator, and a split card's halves'.
CREATE FUNCTION pg_temp.draft_colour_group(payload text) RETURNS integer LANGUAGE sql IMMUTABLE AS $$
    WITH card AS (SELECT payload::jsonb AS c),
    face AS (SELECT c, c -> 'faces' -> 0 AS f FROM card),
    texts AS (
        SELECT coalesce(f ->> 'manaCost', '') || ' ' || coalesce(f ->> 'colorIndicator', '') || ' ' ||
            CASE WHEN c ->> 'layout' IN ('split', 'aftermath') THEN coalesce((
                SELECT string_agg(coalesce(p ->> 'manaCost', '') || ' ' || coalesce(p ->> 'colorIndicator', ''), ' ')
                FROM jsonb_array_elements(coalesce(f -> 'parts', '[]'::jsonb)) p), '') ELSE '' END AS t
        FROM face
    ),
    found AS (SELECT (t LIKE '%W%') AS w, (t LIKE '%U%') AS u, (t LIKE '%B%') AS b, (t LIKE '%R%') AS r, (t LIKE '%G%') AS g FROM texts)
    SELECT CASE (w::int + u::int + b::int + r::int + g::int)
        WHEN 0 THEN 7
        WHEN 1 THEN CASE WHEN w THEN 1 WHEN u THEN 2 WHEN b THEN 3 WHEN r THEN 4 ELSE 5 END
        ELSE 6 END
    FROM found
$$;

-- Backfill 1: every deck still submitted in an existing pod, exactly: Main its Main copies and its drafted basics in the basics
-- (landed), the rest of the member's pool not; a copy whose card data isn't stored is left out.
CREATE TEMPORARY TABLE colour_backfill_card ON COMMIT DROP AS
WITH decks AS (
    SELECT m.account_id, m.pod_id, p.draft_attempt_id, coalesce(p.settings ->> 'mode', 'BOOSTER') AS mode,
           coalesce((SELECT s.created_at FROM saved_deck s WHERE s.account_id = m.account_id AND s.draft_pod_id = m.pod_id), p.updated_at) AS at,
           m.submitted_deck AS deck, p.draft_state AS state
    FROM pod_member m JOIN pod p ON p.id = m.pod_id
    WHERE m.submitted_deck IS NOT NULL AND p.draft_state IS NOT NULL AND p.draft_attempt_id IS NOT NULL
), pool AS (
    SELECT d.account_id, d.pod_id, d.draft_attempt_id, d.mode, d.at, x.copy_id, d.deck, d.state
    FROM decks d, jsonb_array_elements_text(coalesce(d.state -> 'pools' -> (d.account_id::text), '[]'::jsonb)) AS x(copy_id)
), main AS (
    SELECT d.account_id, d.pod_id, e ->> 'copyId' AS copy_id
    FROM decks d, jsonb_array_elements(coalesce(d.deck -> 'copies', '[]'::jsonb)) e
    WHERE coalesce(e ->> 'category', 'MAIN') = 'MAIN'
    UNION
    SELECT d.account_id, d.pod_id, l FROM decks d, jsonb_array_elements_text(coalesce(d.deck -> 'landed', '[]'::jsonb)) l
)
SELECT pool.account_id, pool.pod_id, pool.draft_attempt_id, pool.mode, pool.at,
       pg_temp.draft_colour_group(def.payload) AS grp,
       EXISTS (SELECT 1 FROM main WHERE main.account_id = pool.account_id AND main.pod_id = pool.pod_id AND main.copy_id = pool.copy_id) AS in_main
FROM pool
JOIN LATERAL (SELECT c ->> 'definition' AS digest FROM jsonb_array_elements(pool.state -> 'copies') c WHERE c ->> 'id' = pool.copy_id LIMIT 1) copy ON true
JOIN definition def ON def.digest = copy.digest;

INSERT INTO pod_deck_colours (account_id, draft_attempt_id, pod_id, mode, submitted_at, members, main, side)
SELECT c.account_id, c.draft_attempt_id, c.pod_id, c.mode, c.at,
       ARRAY(SELECT pm.account_id FROM pod_member pm WHERE pm.pod_id = c.pod_id ORDER BY pm.account_id),
       ARRAY[count(*) FILTER (WHERE c.in_main AND c.grp = 1), count(*) FILTER (WHERE c.in_main AND c.grp = 2),
             count(*) FILTER (WHERE c.in_main AND c.grp = 3), count(*) FILTER (WHERE c.in_main AND c.grp = 4),
             count(*) FILTER (WHERE c.in_main AND c.grp = 5), count(*) FILTER (WHERE c.in_main AND c.grp = 6),
             count(*) FILTER (WHERE c.in_main AND c.grp = 7)]::integer[],
       ARRAY[count(*) FILTER (WHERE NOT c.in_main AND c.grp = 1), count(*) FILTER (WHERE NOT c.in_main AND c.grp = 2),
             count(*) FILTER (WHERE NOT c.in_main AND c.grp = 3), count(*) FILTER (WHERE NOT c.in_main AND c.grp = 4),
             count(*) FILTER (WHERE NOT c.in_main AND c.grp = 5), count(*) FILTER (WHERE NOT c.in_main AND c.grp = 6),
             count(*) FILTER (WHERE NOT c.in_main AND c.grp = 7)]::integer[]
FROM colour_backfill_card c
GROUP BY c.account_id, c.draft_attempt_id, c.pod_id, c.mode, c.at;

-- Backfill 2: the draft decks (saved from submitted pod decks, LOB-052) whose pod is gone or no longer holds that submission:
-- Main their Main cards, the rest (Side and Maybe) not, every basic land left out (the supplied basics can't be told from
-- drafted ones); a card is found by its printing, else its name, among the stored card data. The members, mode and draft
-- attempt come from the member's kept draft of that pod (LOB-279) when there is one, else only the member and no mode.
CREATE TEMPORARY TABLE colour_backfill_definition ON COMMIT DROP AS
SELECT DISTINCT ON (k.key) k.key, pg_temp.draft_colour_group(d.payload) AS grp,
       coalesce(d.payload::jsonb -> 'faces' -> 0 ->> 'typeLine', '') LIKE 'Basic %Land%' AS basic
FROM definition d
CROSS JOIN LATERAL (VALUES ('printing:' || (d.payload::jsonb ->> 'printingId')), ('name:' || (d.payload::jsonb ->> 'name'))) AS k(key)
WHERE k.key IS NOT NULL
ORDER BY k.key, d.digest;

CREATE TEMPORARY TABLE colour_backfill_deck ON COMMIT DROP AS
SELECT s.id, s.account_id, s.draft_pod_id AS pod_id, s.created_at,
       r.draft_attempt_id, r.mode, r.members
FROM saved_deck s
LEFT JOIN LATERAL (
    SELECT dr.draft_attempt_id, dr.record::jsonb -> 'summary' -> 'settings' ->> 'mode' AS mode,
           ARRAY(SELECT DISTINCT x::uuid FROM jsonb_array_elements_text(coalesce(dr.record::jsonb -> 'history' -> 'seating', '[]'::jsonb)) x
                 WHERE x ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$') AS members
    FROM draft_record dr WHERE dr.account_id = s.account_id AND dr.pod_id = s.draft_pod_id
    ORDER BY dr.finished_at DESC LIMIT 1
) r ON true
WHERE s.draft_pod_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM pod_deck_colours c WHERE c.account_id = s.account_id AND c.pod_id = s.draft_pod_id);

INSERT INTO pod_deck_colours (account_id, draft_attempt_id, pod_id, mode, submitted_at, members, main, side)
SELECT d.account_id,
       coalesce(d.draft_attempt_id, md5('pod-deck-colours:' || d.id)::uuid), d.pod_id,
       CASE WHEN d.draft_attempt_id IS NULL THEN NULL ELSE coalesce(d.mode, 'BOOSTER') END, d.created_at,
       CASE WHEN d.account_id = ANY (coalesce(d.members, '{}')) THEN d.members ELSE array_append(coalesce(d.members, '{}'), d.account_id) END,
       ARRAY[sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 1), sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 2),
             sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 3), sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 4),
             sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 5), sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 6),
             sum(e.quantity) FILTER (WHERE e.section = 'MAINBOARD' AND g.grp = 7)]::integer[],
       ARRAY[sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 1), sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 2),
             sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 3), sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 4),
             sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 5), sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 6),
             sum(e.quantity) FILTER (WHERE e.section <> 'MAINBOARD' AND g.grp = 7)]::integer[]
FROM colour_backfill_deck d
JOIN deck_entry e ON e.deck_id = d.id
JOIN colour_backfill_definition g ON g.key = coalesce('printing:' || e.printing_id, 'name:' || e.name)
WHERE NOT g.basic
GROUP BY d.id, d.account_id, d.draft_attempt_id, d.pod_id, d.mode, d.created_at, d.members;

-- sum() of no rows is null: those groups had none
UPDATE pod_deck_colours SET main = ARRAY(SELECT coalesce(x, 0) FROM unnest(main) WITH ORDINALITY AS u(x, o) ORDER BY o),
    side = ARRAY(SELECT coalesce(x, 0) FROM unnest(side) WITH ORDINALITY AS u(x, o) ORDER BY o)
WHERE array_position(main, NULL) IS NOT NULL OR array_position(side, NULL) IS NOT NULL;

DROP FUNCTION pg_temp.draft_colour_group(text);
