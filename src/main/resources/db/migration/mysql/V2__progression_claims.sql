CREATE TABLE IF NOT EXISTS levelexp_progression_claims (
    player_uuid CHAR(36) NOT NULL,
    source_key VARCHAR(120) NOT NULL,
    claim_key VARCHAR(255) NOT NULL,
    claimed_at_epoch_ms BIGINT NOT NULL,
    PRIMARY KEY (player_uuid, source_key, claim_key),
    CONSTRAINT fk_levelexp_progression_claims_profile
        FOREIGN KEY (player_uuid) REFERENCES levelexp_profiles(player_uuid)
        ON DELETE CASCADE
);

CREATE INDEX idx_levelexp_progression_claims_source_claim
    ON levelexp_progression_claims (source_key, claim_key);
