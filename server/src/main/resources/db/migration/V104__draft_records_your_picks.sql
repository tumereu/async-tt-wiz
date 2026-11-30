-- DRF-333 (owner, 2026-11-30): a kept Winston, Winchester, Grid, Rochester or Rotisserie draft (LOB-279) now keeps each of the
-- drafter's own picks with what they could choose from, for its "Your picks". The drafts of these modes kept before can't be
-- rebuilt (their records kept only the takes, and the pods' states never kept Winston's and Winchester's piles): dropped, as
-- the owner chose. Booster, Glimpse, Custom booster and Arena drafts stay as they are.
DELETE FROM draft_record
WHERE record::json -> 'summary' -> 'settings' ->> 'mode' IN ('WINSTON', 'WINCHESTER', 'GRID', 'ROCHESTER', 'ROTISSERIE');
