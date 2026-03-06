# RELEASE CHECKLIST - LevelEXP

## Obiettivo
Checklist operativa per rilasci ripetibili di `LevelEXP` con gate tecnici e documentazione minima obbligatoria.

## Gate obbligatori
1. Build e test base:
   - `./gradlew clean test`
2. Quality gate coverage core-focused:
   - `./gradlew qualityGate`
3. Integrazione MySQL:
   - `./gradlew testMysql`
4. Smoke SQLite locale:
   - `./scripts/smoke/run_smoke_sqlite.sh`
5. Smoke MySQL Docker locale:
   - `./scripts/smoke/run_smoke_mysql.sh`
6. Smoke MySQL multi-node locale:
   - `./scripts/smoke/run_smoke_mysql_multi_node.sh`
7. Aggregato completo:
   - `./gradlew preReleaseCheck`

## Verifiche output smoke
1. Esiste marker latest SQLite: `.smoke/reports/latest_sqlite.txt`.
2. Esiste marker latest MySQL: `.smoke/reports/latest_mysql.txt`.
3. Esiste marker latest MySQL multi-node: `.smoke/reports/latest_mysql_multi_node.txt`.
4. Ogni report scenario contiene:
   - `report.md`
   - `report.json`
   - `assertions.csv`
   - `server.log` (sqlite/mysql) oppure `node-a.log` + `node-b.log` (multi-node)
5. Tutti i report hanno `status=PASS`.

## Verifiche documentali
1. `docs/CHANGELOG.md` aggiornato.
2. Sezione `Breaking changes` compilata (anche se vuota).
3. Sezione `Migration notes` compilata per ogni breaking change.
4. Sezione `Known limitations` aggiornata.

## Go / No-Go
1. `GO` se tutti i gate passano e changelog è aggiornato.
2. `NO-GO` se fallisce anche un solo gate tecnico o manca una migration note per breaking change.
