CREATE TABLE IF NOT EXISTS levelexp_progression_claims (
    player_uuid TEXT NOT NULL,
    source_key TEXT NOT NULL,
    claim_key TEXT NOT NULL,
    claimed_at_epoch_ms INTEGER NOT NULL,
    PRIMARY KEY (player_uuid, source_key, claim_key),
    FOREIGN KEY (player_uuid) REFERENCES levelexp_profiles(player_uuid)
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_levelexp_progression_claims_source_claim
    ON levelexp_progression_claims (source_key, claim_key);
