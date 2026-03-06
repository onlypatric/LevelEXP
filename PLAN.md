# Piano Setup Completo `LevelEXP` (Paper 1.21.11) + Outline Architettura + Roadmap Futuro

## Sintesi
Costruiremo solo lo scheletro completo e decision-complete del plugin `LevelEXP`, pronto per sviluppo incrementale, con:
- bootstrap Paper 1.21.11
- integrazione `minecraft-common-lib` (embed jar locale)
- struttura domini/servizi/eventi/config gia definita
- storage `MySQL primario + SQLite fallback`
- API pubblica per altri plugin (`Service + Events + PlaceholderAPI opzionale`)
- documentazione di roadmap per completare il plugin.

## Decisioni bloccate
- Coordinate: `it.patric:levelexp`
- Java 21
- Build: Gradle
- Common-lib: `-PcommonLibJar` con default locale workspace
- Storage: MySQL primario + SQLite fallback
- API esterna: Service + Events + PlaceholderAPI softdepend
- Curva livelli: formula esponenziale
- Sorgenti punti v1: API + comandi + hook vanilla preset configurabile
- Reward: comandi console + callback Java
- Reward replay: one-time per livello
- Downlevel: consentito
- GUI: common-lib GUI + adapter InvUI
- Bossbar: sempre attiva con toggle
- Dialog: da GUI apertura dialog bool (`DialogInput.bool` in fase implementativa)
- Comando root: `/levelexp` alias `/lvl`

## Deliverable setup
- struttura gradle completa
- classi skeleton compilabili
- test scaffold unit + MockBukkit
- docs architettura + roadmap

## Next
Vedi:
- `docs/ARCHITECTURE.md`
- `docs/FUTURE-IMPLEMENTATION-ROADMAP.md`
