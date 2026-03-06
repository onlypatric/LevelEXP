CREATE TABLE IF NOT EXISTS levelexp_cluster_changes (
    change_id INTEGER PRIMARY KEY AUTOINCREMENT,
    player_uuid TEXT NOT NULL,
    source_node_id TEXT NOT NULL,
    points INTEGER NOT NULL,
    level INTEGER NOT NULL,
    bossbar_enabled INTEGER NOT NULL,
    reason TEXT NOT NULL,
    changed_at_epoch_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_levelexp_cluster_changes_changed_at
    ON levelexp_cluster_changes (changed_at_epoch_ms);

CREATE INDEX IF NOT EXISTS idx_levelexp_cluster_changes_player_id
    ON levelexp_cluster_changes (player_uuid, change_id);
