-- DRF-069: a member's unconfirmed Grid, Rochester, Rotisserie or Winchester choice (a DraftChoice): private local intent,
-- kept across tab switches, app restarts and the member's other devices. Deleted by the member's next move there, when it is
-- read after it stopped being possible, and whenever the draft attempt ends.
CREATE TABLE pod_draft_choice (
    pod_id uuid NOT NULL REFERENCES pod(id) ON DELETE CASCADE,
    draft_attempt_id uuid NOT NULL,
    account_id uuid NOT NULL REFERENCES account(id) ON DELETE CASCADE,
    choice jsonb NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (pod_id, draft_attempt_id, account_id)
);
