# SEMVER STRATEGY - LevelEXP

## Versione corrente target
`1.0.0`

## Semantica adottata in Milestone E
1. `rc` in questo progetto non implica freeze API totale.
2. Breaking changes sono consentiti fino alla release stabile `1.0.0`.
3. Ogni breaking change deve essere documentato con migration note esplicita.

## Regole di incremento versione
1. Patch (`x.y.Z`): fix non breaking, nessun cambio di contratto pubblico.
2. Minor (`x.Y.z`): nuove capability backward-compatible o estensioni additive.
3. Major (`X.y.z`): cambi incompatibili intenzionali.

## Policy post-1.0.0
1. Patch (`1.0.x`) per fix non breaking.
2. Minor (`1.x.0`) per capability additive backward-compatible.
3. Major (`x.0.0`) per cambi incompatibili intenzionali.

## Contratti pubblici da tracciare
1. `LevelExpService`.
2. Eventi Bukkit pubblici (`LevelChangedEvent`, `LevelUpEvent`, `LevelDownEvent`).
3. Placeholder `%levelexp_*`.

## Obbligo migration note
1. Per ogni breaking change, aggiungere in changelog:
   - cosa cambia;
   - impatto su plugin integratori;
   - azione di migrazione consigliata.
