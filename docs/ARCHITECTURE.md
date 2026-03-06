# ARCHITECTURE - LevelEXP

## Obiettivo
Level manager virtuale con punti/level custom, estendibile da altri plugin.

## Layer
- `api`: contratti pubblici (service, model, event, reward callback)
- `core.domain`: regole pure (formula livelli, risoluzione stato, reward policy)
- `core.service`: orchestrazione use-case applicativi
- `core.port`: porte persistence/integration
- `infrastructure`: adapter storage/reward executor
- `integration`: PAPI, GUI, Dialog, vanilla listeners
- `bootstrap`: wiring plugin + common-lib runtime

## Data flow (alto livello)
1. Ingresso evento/comando/API
2. `LevelExpServiceImpl` valida e applica delta punti
3. `LevelStateResolver` calcola stato livello/progresso
4. `RewardPolicyService` decide dispatch reward
5. Persistenza via `ProfileRepository` (router mysql/sqlite)
6. Emissione eventi Bukkit + refresh bossbar/gui + placeholders

## Storage strategy
- Primario: MySQL
- Fallback: SQLite
- Router runtime sceglie repository in base a config e raggiungibilita.
- In multi-server (`cluster.enabled=true`) la consistenza write-path usa lock transazionale per-player su MySQL.
- Sync cross-node UX usa change-log DB (`levelexp_cluster_changes`) con reconcile periodico.

## Public integration contract
- `LevelExpService` registrato in Bukkit `ServicesManager`
- Eventi Bukkit pubblici su cambi livello
- PlaceholderAPI opzionale (no hard depend)
- Reward callback key per plugin terzi

## Non-goals di questo scaffold
- migrazioni DB definitive
- tuning performance/storage concurrency avanzato
- completezza logica reward/hook

## Multi-server notes (Milestone F)
1. Modello coerenza:
   - write-path forte (transazione + row lock);
   - read/UX reconcile soft real-time.
2. Backplane:
   - MySQL-only (nessun Redis broker).
3. Degraded mode:
   - con backend non-MySQL il cluster passa in degraded (single-node semantics).
