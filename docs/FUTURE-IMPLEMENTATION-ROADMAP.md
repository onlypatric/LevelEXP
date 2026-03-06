# FUTURE IMPLEMENTATION ROADMAP

## Milestone A - Core business completion
- Implementare completamente `LevelExpServiceImpl`
- Completare regole add/remove/set/recompute con edge cases
- Hardening eventi `LevelChanged/Up/Down`

## Milestone B - Storage completion
- Implementare CRUD reale MySQL/SQLite
- Migrazione schema idempotente
- Retry/health checks fallback storage

## Milestone C - Integrations completion
- GUI profilo livello completa
- Dialog bool da GUI per toggle bossbar
- Bossbar runtime policy completa
- Placeholder coverage completa

## Milestone D - Vanilla hooks completion
- Preset eventi vanilla completo configurabile
- Weight per evento e reason tracking
- Safeguard anti-spam hook

## Milestone E - Quality hardening
- Aumentare unit/integration test coverage
- Smoke end-to-end in server Paper locale
- Checklist pre-release e semver strategy

## Milestone F - Multi-server production completion (COMPLETED)
- Sync cross-node MySQL-only con change-log `levelexp_cluster_changes`
- Lock/coerenza write path forte per-player (transaction + row lock)
- Modalita degraded automatica con backend non-MySQL
- Comandi operativi cluster (`status`, `resync`)
- Smoke locale multi-node (`mysql_multi_node`) con report dedicato
