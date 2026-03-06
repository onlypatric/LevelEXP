CREATE TABLE IF NOT EXISTS levelexp_profiles (
    player_uuid CHAR(36) PRIMARY KEY,
    points BIGINT NOT NULL,
    bossbar_enabled BOOLEAN NOT NULL,
    updated_at_epoch_ms BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS levelexp_rewards_awarded (
    player_uuid CHAR(36) NOT NULL,
    level INT NOT NULL,
    awarded_at_epoch_ms BIGINT NOT NULL,
    PRIMARY KEY (player_uuid, level),
    CONSTRAINT fk_levelexp_rewards_profile
        FOREIGN KEY (player_uuid) REFERENCES levelexp_profiles(player_uuid)
        ON DELETE CASCADE
);
