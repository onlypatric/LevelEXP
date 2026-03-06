CREATE TABLE IF NOT EXISTS levelexp_cluster_changes (
    change_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    player_uuid CHAR(36) NOT NULL,
    source_node_id VARCHAR(80) NOT NULL,
    points BIGINT NOT NULL,
    level INT NOT NULL,
    bossbar_enabled BOOLEAN NOT NULL,
    reason VARCHAR(255) NOT NULL,
    changed_at_epoch_ms BIGINT NOT NULL
);

CREATE INDEX idx_levelexp_cluster_changes_changed_at
    ON levelexp_cluster_changes (changed_at_epoch_ms);

CREATE INDEX idx_levelexp_cluster_changes_player_id
    ON levelexp_cluster_changes (player_uuid, change_id);
