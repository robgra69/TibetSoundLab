# TibetSound Lab (Android)

Applicazione nativa Android (Kotlin + Jetpack Compose + Material 3 + Room SQLite) completamente **offline** per l'analisi acustica multi-parametrica, la valutazione qualitativa (0–100), la catalogazione e la certificazione PDF delle campane tibetane.

## Guida Rapida: Decompressione e Caricamento su GitHub

1. **Decomprimi questo file ZIP** sul tuo PC in una cartella (es. `TibetSoundLab`).
2. **Carica su GitHub:**
   - **Da Terminale / Git Bash (consigliato, carica anche le cartelle nascoste `.github` e `.gitignore`):**
     ```bash
     git init -b main
     git add .
     git commit -m "Initial commit: TibetSound Lab"
     git remote add origin https://github.com/<TUO_UTENTE>/<NOME_REPO>.git
     git push -u origin main
     ```
   - **Da Browser (Sito Web GitHub):**
     1. Crea un repository vuoto su GitHub (senza README né .gitignore).
     2. Clicca su **uploading an existing file** e trascina tutte le cartelle e i file estratti (`app`, `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `README.md`), poi clicca **Commit changes**.
     3. Poiché i browser ignorano le cartelle nascoste che iniziano con il punto (`.github`), clicca su **Add file -> Create new file**, scrivi `.github/workflows/build-apk.yml` come percorso e incolla il contenuto del file `github-workflow-backup/build-apk.yml` incluso in questo ZIP.
3. **Scarica l'APK compilato:**
   - Vai nella scheda **Actions** del tuo repository GitHub, attendi il completamento del workflow (~2-3 minuti) e scarica l'artefatto **`TibetSoundLab-debug-apk`** (o **`TibetSoundLab-release-signed-apk`** se hai configurato i 4 Secrets del keystore).
