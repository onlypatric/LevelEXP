# CHANGELOG - LevelEXP

## [1.0.0] - 2026-03-06

### Highlights
- Milestone F completata: supporto multi-paper production su MySQL.
- Write-path cross-node con consistenza forte (row lock transazionale per-player).
- Sync UX cross-node soft real-time tramite `levelexp_cluster_changes`.
- Nuovi comandi admin cluster:
  - `/levelexp cluster status`
  - `/levelexp cluster resync <player>`
- Smoke multi-node introdotto (`run_smoke_mysql_multi_node.sh`).

### Breaking changes
- Nessuna rottura delle firme pubbliche `LevelExpService` o eventi Bukkit.

### Migration notes
- Nuova migrazione DB:
  - `V4__cluster_changes.sql` (MySQL/SQLite).
- Se usi deployment multi-server:
  - imposta `storage.mode=mysql`;
  - verifica `cluster.enabled=true` e `cluster.node_id` univoco per nodo.

### Known limitations
- Modalità multi-server garantita solo su backend MySQL.
- Con backend SQLite il plugin resta operativo in `degraded mode` (single-node semantics).
