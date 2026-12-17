# Banco di prova del motore audio

Genera campane sintetiche con valori **noti** (frequenza, RT60, battimento, rumore, rattle, clipping, offset DC, durata)
e confronta le misure del codice reale (`AudioAnalyzerEngine`, `QualityScorer`) con la verità.
Non dipende da Android: gli stub in `stubs/` sostituiscono le sole classi `android.*` e l'annotazione `@Serializable`.

    KOTLINC_HOME=/percorso/kotlinc ./validation/run.sh

- `Test1_accuratezza.kt`: precisione di RT60/T20/EDT, effetto del rumore, frequenza e cents, battimento, ripetibilità.
- `Test3_robustezza.kt`: livello di registrazione, durata, frequenze estreme, rumori metallici, clipping, segnali degeneri, deriva.

Va rieseguito dopo ogni modifica al motore o alle soglie. Non sostituisce la validazione su campane reali
(vedi `docs/PROTOCOLLO_VALIDAZIONE.md`).
