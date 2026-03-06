CREATE TABLE IF NOT EXISTS levelexp_player_meta (
    player_uuid TEXT PRIMARY KEY,
    last_adv_sync_level INTEGER NOT NULL DEFAULT 0,
    updated_at_epoch_ms INTEGER NOT NULL,
    FOREIGN KEY (player_uuid) REFERENCES levelexp_profiles(player_uuid)
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_levelexp_player_meta_sync_level
    ON levelexp_player_meta (last_adv_sync_level);
