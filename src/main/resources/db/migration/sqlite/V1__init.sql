CREATE TABLE IF NOT EXISTS levelexp_profiles (
    player_uuid TEXT PRIMARY KEY,
    points INTEGER NOT NULL,
    bossbar_enabled INTEGER NOT NULL,
    updated_at_epoch_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS levelexp_rewards_awarded (
    player_uuid TEXT NOT NULL,
    level INTEGER NOT NULL,
    awarded_at_epoch_ms INTEGER NOT NULL,
    PRIMARY KEY (player_uuid, level),
    FOREIGN KEY (player_uuid) REFERENCES levelexp_profiles(player_uuid)
        ON DELETE CASCADE
);
