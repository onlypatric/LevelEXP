CREATE TABLE IF NOT EXISTS levelexp_player_meta (
    player_uuid CHAR(36) PRIMARY KEY,
    last_adv_sync_level INT NOT NULL DEFAULT 0,
    updated_at_epoch_ms BIGINT NOT NULL,
    CONSTRAINT fk_levelexp_player_meta_profile
        FOREIGN KEY (player_uuid) REFERENCES levelexp_profiles(player_uuid)
        ON DELETE CASCADE
);

CREATE INDEX idx_levelexp_player_meta_sync_level
    ON levelexp_player_meta (last_adv_sync_level);
