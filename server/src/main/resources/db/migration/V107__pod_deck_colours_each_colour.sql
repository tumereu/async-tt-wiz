-- LOB-286, LOB-288 (owner, 2026-12-17: "divide multicolor into each of its colors"): pod_deck_colours counts a card in each of its
-- colours. main and side hold six counts each, in DraftColours' order: white, blue, black, red, green (the cards of that colour, a
-- multicoloured card in each of its colours) and colourless; cards is how many of the member's drafted cards were counted, Main or
-- not, each once (the whole the colours' shares are of). Every row kept so far is counted again from what V106 counted it from: its
-- pod still there exactly, else its draft deck (basic lands left out); a row with neither left keeps its one-colour and colourless
-- counts, its multicoloured cards counted in cards only.
ALTER TABLE pod_deck_colours ADD COLUMN cards integer;
ALTER TABLE pod_deck_colours DROP CONSTRAINT pod_deck_colours_main_check, DROP CONSTRAINT pod_deck_colours_side_check;

-- A card's colours as DraftColours.colours gives them: the colour letters of its front face's mana cost and colour indicator, and a
-- split card's halves' (as V106's groups)
CREATE FUNCTION pg_temp.draft_colour_letters(payload text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
    WITH card AS (SELECT payload::jsonb AS c),
    face AS (SELECT c, c -> 'faces' -> 0 AS f FROM card),
    texts AS (
        SELECT coalesce(f ->> 'manaCost', '') || ' ' || coalesce(f ->> 'colorIndicator', '') || ' ' ||
            CASE WHEN c ->> 'layout' IN ('split', 'aftermath') THEN coalesce((
                SELECT string_agg(coalesce(p ->> 'manaCost', '') || ' ' || coalesce(p ->> 'colorIndicator', ''), ' ')
                FROM jsonb_array_elements(coalesce(f -> 'parts', '[]'::jsonb)) p), '') ELSE '' END AS t
        FROM face
    )
    SELECT CASE WHEN t LIKE '%W%' THEN 'W' ELSE '' END || CASE WHEN t LIKE '%U%' THEN 'U' ELSE '' END ||
           CASE WHEN t LIKE '%B%' THEN 'B' ELSE '' END || CASE WHEN t LIKE '%R%' THEN 'R' ELSE '' END ||
           CASE WHEN t LIKE '%G%' THEN 'G' ELSE '' END
    FROM texts
$$;

-- What each card counts toward: one for each of its colours, or colourless
CREATE FUNCTION pg_temp.draft_colour_counts(letters text, n integer) RETURNS integer[] LANGUAGE sql IMMUTABLE AS $$
    SELECT ARRAY[CASE WHEN letters LIKE '%W%' THEN n ELSE 0 END, CASE WHEN letters LIKE '%U%' THEN n ELSE 0 END,
                 CASE WHEN letters LIKE '%B%' THEN n ELSE 0 END, CASE WHEN letters LIKE '%R%' THEN n ELSE 0 END,
                 CASE WHEN letters LIKE '%G%' THEN n ELSE 0 END, CASE WHEN letters = '' THEN n ELSE 0 END]
$$;

CREATE TEMPORARY TABLE colour_recount_card (account_id uuid, draft_attempt_id uuid, letters text, n integer, in_main boolean) ON COMMIT DROP;

-- 1: the decks still submitted in their pod, exactly as V106's first backfill and the submit count them: Main its Main copies and its
-- drafted basics in the basics (landed), the rest of the member's pool not; a copy whose card data isn't stored is left out
INSERT INTO colour_recount_card
WITH decks AS (
    SELECT m.account_id, p.draft_attempt_id, m.submitted_deck AS deck, p.draft_state AS state
    FROM pod_member m JOIN pod p ON p.id = m.pod_id
    JOIN pod_deck_colours k ON k.account_id = m.account_id AND k.draft_attempt_id = p.draft_attempt_id
    WHERE m.submitted_deck IS NOT NULL AND p.draft_state IS NOT NULL
), pool AS (
    SELECT d.account_id, d.draft_attempt_id, x.copy_id, d.deck, d.state
    FROM decks d, jsonb_array_elements_text(coalesce(d.state -> 'pools' -> (d.account_id::text), '[]'::jsonb)) AS x(copy_id)
), main AS (
    SELECT d.account_id, d.draft_attempt_id, e ->> 'copyId' AS copy_id
    FROM decks d, jsonb_array_elements(coalesce(d.deck -> 'copies', '[]'::jsonb)) e
    WHERE coalesce(e ->> 'category', 'MAIN') = 'MAIN'
    UNION
    SELECT d.account_id, d.draft_attempt_id, l FROM decks d, jsonb_array_elements_text(coalesce(d.deck -> 'landed', '[]'::jsonb)) l
)
SELECT pool.account_id, pool.draft_attempt_id, pg_temp.draft_colour_letters(def.payload), 1,
       EXISTS (SELECT 1 FROM main WHERE main.account_id = pool.account_id AND main.draft_attempt_id = pool.draft_attempt_id
           AND main.copy_id = pool.copy_id)
FROM pool
JOIN LATERAL (SELECT c ->> 'definition' AS digest FROM jsonb_array_elements(pool.state -> 'copies') c WHERE c ->> 'id' = pool.copy_id LIMIT 1) copy ON true
JOIN definition def ON def.digest = copy.digest;

-- 2: the others from the member's draft deck of that pod (the latest saved), as V106's second backfill: Main its Main cards, the rest
-- (Side and Maybe) not, every basic land left out; a card found by its printing, else its name, among the stored card data
CREATE TEMPORARY TABLE colour_recount_definition ON COMMIT DROP AS
SELECT DISTINCT ON (k.key) k.key, pg_temp.draft_colour_letters(d.payload) AS letters,
       coalesce(d.payload::jsonb -> 'faces' -> 0 ->> 'typeLine', '') LIKE 'Basic %Land%' AS basic
FROM definition d
CROSS JOIN LATERAL (VALUES ('printing:' || (d.payload::jsonb ->> 'printingId')), ('name:' || (d.payload::jsonb ->> 'name'))) AS k(key)
WHERE k.key IS NOT NULL
ORDER BY k.key, d.digest;

INSERT INTO colour_recount_card
SELECT k.account_id, k.draft_attempt_id, g.letters, e.quantity, e.section = 'MAINBOARD'
FROM pod_deck_colours k
JOIN LATERAL (SELECT s.id FROM saved_deck s WHERE s.account_id = k.account_id AND s.draft_pod_id = k.pod_id
              ORDER BY s.created_at DESC, s.id LIMIT 1) s ON true
JOIN deck_entry e ON e.deck_id = s.id
JOIN colour_recount_definition g ON g.key = coalesce('printing:' || e.printing_id, 'name:' || e.name)
WHERE NOT g.basic
  AND NOT EXISTS (SELECT 1 FROM colour_recount_card c WHERE c.account_id = k.account_id AND c.draft_attempt_id = k.draft_attempt_id);

CREATE TEMPORARY TABLE colour_recount ON COMMIT DROP AS
SELECT c.account_id, c.draft_attempt_id,
       ARRAY(SELECT sum(x) FROM colour_recount_card c2, unnest(pg_temp.draft_colour_counts(c2.letters, c2.n)) WITH ORDINALITY AS u(x, o)
             WHERE c2.account_id = c.account_id AND c2.draft_attempt_id = c.draft_attempt_id AND c2.in_main GROUP BY o ORDER BY o) AS main,
       ARRAY(SELECT sum(x) FROM colour_recount_card c2, unnest(pg_temp.draft_colour_counts(c2.letters, c2.n)) WITH ORDINALITY AS u(x, o)
             WHERE c2.account_id = c.account_id AND c2.draft_attempt_id = c.draft_attempt_id AND NOT c2.in_main GROUP BY o ORDER BY o) AS side,
       sum(c.n) AS cards
FROM colour_recount_card c
GROUP BY c.account_id, c.draft_attempt_id;

UPDATE pod_deck_colours k SET
    main = CASE WHEN cardinality(r.main) = 6 THEN r.main::integer[] ELSE ARRAY[0, 0, 0, 0, 0, 0] END,
    side = CASE WHEN cardinality(r.side) = 6 THEN r.side::integer[] ELSE ARRAY[0, 0, 0, 0, 0, 0] END,
    cards = r.cards
FROM colour_recount r
WHERE r.account_id = k.account_id AND r.draft_attempt_id = k.draft_attempt_id;

-- 3: a row with neither its pod nor its draft deck left: its one-colour and colourless counts as they were (white … green, colourless),
-- its multicoloured cards in cards only
UPDATE pod_deck_colours SET
    cards = (SELECT coalesce(sum(x), 0) FROM unnest(main) x) + (SELECT coalesce(sum(x), 0) FROM unnest(side) x),
    main = ARRAY[main[1], main[2], main[3], main[4], main[5], main[7]],
    side = ARRAY[side[1], side[2], side[3], side[4], side[5], side[7]]
WHERE cards IS NULL;

ALTER TABLE pod_deck_colours ALTER COLUMN cards SET NOT NULL;
ALTER TABLE pod_deck_colours ADD CONSTRAINT pod_deck_colours_main_check CHECK (cardinality(main) = 6),
    ADD CONSTRAINT pod_deck_colours_side_check CHECK (cardinality(side) = 6);

DROP FUNCTION pg_temp.draft_colour_counts(text, integer);
DROP FUNCTION pg_temp.draft_colour_letters(text);
