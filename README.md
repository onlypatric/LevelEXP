# LevelEXP

Plugin Paper `1.21.11` per gestione livelli custom virtuali (counter punti + livello) con API pubblica per altri plugin.

## Stato progetto
Milestone A-F completate con focus production su multi-server MySQL:
- write-path forte cross-node (`row lock tx`);
- sync UX cross-node soft real-time via change-log DB;
- gate qualità + smoke locale (`SQLite`, `MySQL`, `MySQL multi-node`);
- checklist pre-release e strategia semver esplicita.

## Stack tecnico
- Java 21
- Paper API `1.21.11-R0.1-SNAPSHOT`
- Build: Gradle + Shadow
- Common-lib: jar locale embed-first

## Build
```bash
cd /Users/patric/Documents/Minecraft/LevelEXP
./gradlew clean test -PcommonLibJar=../minecraft-common-lib/build/libs/minecraft-common-lib-2.1.0.jar
./gradlew shadowJar -PcommonLibJar=../minecraft-common-lib/build/libs/minecraft-common-lib-2.1.0.jar
```

Se non passi `-PcommonLibJar`, il build usa di default:
`../minecraft-common-lib/build/libs/minecraft-common-lib-2.1.0.jar`

## Quality Gate Milestone E
```bash
cd /Users/patric/Documents/Minecraft/LevelEXP
./gradlew qualityGate
./gradlew testMysql
./scripts/smoke/run_smoke_sqlite.sh
./scripts/smoke/run_smoke_mysql.sh
./scripts/smoke/run_smoke_mysql_multi_node.sh
./gradlew preReleaseCheck
./gradlew smokeMultiNodeCheck
```

## Contratto pubblico
Service Bukkit + API Java:
- `LevelExpService`

Eventi Bukkit:
- `LevelChangedEvent`
- `LevelUpEvent`
- `LevelDownEvent`

Semantica Milestone A:
- `setLevel(..., recalcPoints=false)` allinea comunque i punti alla soglia minima del livello target.
- `addPoints/removePoints` con amount `<= 0` eseguono no-op esplicito (niente recompute implicito).
- chiamate async a `LevelExpService` sono supportate: eventi/reward Bukkit vengono deferred sul main thread.

Placeholder (se PlaceholderAPI presente):
- `%levelexp_level%`
- `%levelexp_points%`
- `%levelexp_progress_pct%`
- `%levelexp_next_level_points%`
- `%levelexp_bossbar_enabled%`

## Config principali
- `config.yml`: storage, curva livelli, bossbar, gui, hook vanilla
- `config.yml` sezione `cluster`: orchestrazione multi-paper MySQL (`enabled`, `node_id`, polling/replay/degraded mode)
- `messages.yml`: testi utente/plugin
- `levels.yml`: override soglie livello opzionali
- `rewards.yml`: reward per livello (command + callback key)

## Release Discipline
- checklist: `docs/RELEASE-CHECKLIST.md`
- semver strategy: `docs/SEMVER-STRATEGY.md`
- changelog: `docs/CHANGELOG.md`
