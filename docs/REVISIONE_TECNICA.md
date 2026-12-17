# Revisione tecnica definitiva — TibetSound Lab

Questo documento riassume cosa è stato verificato, corretto e cosa resta da validare. Le misure del motore sono state
controllate eseguendo il **codice reale** (`AudioAnalyzerEngine` + `QualityScorer`) su segnali sintetici con valori noti
(`validation/`). Le parti Android (interfaccia, database, backup) sono state riviste leggendo il codice: la build va
verificata su GitHub Actions e il comportamento su un dispositivo.

## 1. Taratura delle rilevazioni

| Parametro | Problema trovato | Correzione | Esito sul banco di prova |
|---|---|---|---|
| RT60 | `RT60 = 2,85 × T20`: sottostima costante del 5 % rispetto a ISO 3382 | `RT60 = 3 × T20` (T20 = tempo per −20 dB) | verità 30 s → 28,5 s prima, **30,0 s** dopo |
| Rumore di fondo | La stima usava il minimo tra coda registrata e calibrazione (anche vecchia): con ambiente rumoroso il RT60 saliva senza avvisi | La coda piatta è riconosciuta come rumore reale e ha la precedenza; S/N misurato sulla registrazione; avviso se S/N < 31 dB | rumore −50 dBFS: 58 s → **30,1 s**; −40 dBFS: 241 s → **30,8 s** + avviso |
| Registrazione troncata | Se la registrazione finisce durante il decadimento, il RT60 era sottostimato in silenzio | Correzione di coda di Schroeder + avviso "registrazione più breve del decadimento" | RT60 vero 60 s, 15 s di registrazione: 35,5 s → **45,1 s** + avviso |
| Offset continuo (DC) | Falsava RMS e curva di decadimento | Rimosso a monte | DC 0,2: RT60 35,4 s → **30,0 s** |
| Stabilità intonativa | Misurata sul picco singolo anche nel rumore e "saltava" tra i due modi del battimento: 5–20 cent su un segnale perfetto | Baricentro del picco, finestre solo con S/N ≥ 20 dB, finestra adattiva alle campane gravi | segnale perfetto (verità 0 cent): **0,2–0,7 cent**; con battimento 1,6 Hz 3,1–3,6 cent (interferenza reale tra i due modi) |
| HNR | Il modo gemello del battimento contava come rumore e il valore non cambiava col rumore (18,8 dB fisso) | Tutti i picchi spettrali sono energia tonale; la misura ora risponde al rumore | rumore −40 dBFS: 44 → **40,1 dB** |
| Parziali | Soglia 3,2× il rumore locale: falsi picchi da rumore (8 parziali con rumore alto) | Soglia 5× (falsi positivi per bin da ~3·10⁻⁴ a ~3·10⁻⁹) | rumore −40 dBFS: 8 → **3 parziali**, consonanza 66 → **95** |
| Rumori metallici | La regola `HNR < 14` non scattava mai | Energia non tonale in alta banda superiore a quella spiegabile dal rumore misurato | rattle ≥ −30 dB relativi: **rilevato** (prima mai) |
| Clipping | Nessun avviso | Avviso se > 0,1 % dei campioni è saturo | segnale saturato: **segnalato** |
| Verdetti testuali | Frasi positive indipendenti dalle misure | Frasi condizionate ai dati + nota "Misura indicativa" quando ci sono avvisi | — |

Invariati e verificati: frequenza fondamentale (errore < 0,03 cent da 65 Hz a 1,2 kHz), note e cents 432/440 Hz,
frequenza del battimento (esatta da 0,5 a 7 Hz), EDT (30,0 s su 30 s), ripetibilità del punteggio
(deviazione standard 0,3–0,5 punti su 12 repliche con rumore diverso).

### Definizioni usate (per leggere correttamente certificato e CSV)
- **T20** = tempo (s) necessario per scendere di 20 dB (regressione −5…−25 dB). **T30** = idem su 30 dB.
- **RT60** = 3 × T20 (equivale a 2 × T30), come da ISO 3382.
- **EDT** = tempo estrapolato a 60 dB dai primi 10 dB della curva di Schroeder.
- **Q** = 0,4548 · f · RT60.

### Limiti noti (da validare con campane reali)
1. **Le soglie di punteggio** (sustain 14/20/28 s, HNR 26/31/35 dB, stabilità 3,5/2/1 cent, pesi) sono scelte di progetto,
   non ancora confrontate con giudizi indipendenti. Vedi `docs/PROTOCOLLO_VALIDAZIONE.md`.
2. **HNR**: dopo la correzione la scala è più alta (le registrazioni pulite saturano a 44 dB). Le soglie 26/31/35 dB vanno
   ricalibrate sui valori reali che raccoglierai. L'offset empirico di +10 dB è rimasto.
3. **Compensazione dei bassi** (+5,8 dB a 35 Hz fino a 220 Hz) è un'ipotesi sul microfono dei telefoni, non misurata.
4. **Profondità del battimento**: sovrastima di circa 8 punti (70 % vero → 78 %).
5. **Rilevazione rumori metallici**: soglia prudente (≈ −30 dB relativi); rumori più deboli non vengono segnalati.
6. Il microfono del telefono non è calibrato in SPL: i valori sono relativi (dBFS), non livelli sonori assoluti.

## 2. Archiviazione, backup e ripristino
- **Database**: eliminata la cancellazione automatica dei dati a ogni cambio di schema (resta solo per la vecchia v1).
  Migrazioni in `TibetSoundApp.ALL_MIGRATIONS`; schemi esportati in `app/schemas/` (da tenere nel repository).
- **Copie di sicurezza del database**: una al giorno (ultime 3) e una prima di ogni importazione, in `files/db_backup/`.
- **Backup ZIP**: creato su file temporaneo, riaperto e verificato prima di sostituire il precedente; contiene
  `backup_manifest.json` (conteggi), catalogo, set salvati, foto e audio. Avvisa se foto/audio citati non esistono più.
- **Ripristino**: lettura in streaming (niente ZIP intero in memoria: prima rischio di esaurire la memoria con molti audio),
  transazione unica (o tutto o niente), percorsi foto/audio e `wavFilePath` delle analisi rimappati sul nuovo dispositivo,
  protezione zip-slip, controllo di coerenza col manifest, messaggio con numero di file ripristinati e mancanti.
- **Backup automatico Android**: regole in `backup_rules.xml` e `data_extraction_rules.xml` (database, foto, audio sì;
  esportazioni temporanee no), anche per il trasferimento da telefono a telefono.
- **Foto**: il file della fotocamera in corso ora sopravvive alla chiusura dell'app durante lo scatto.

## 3. Funzionamento
- **Modalità manuale** ("fino al silenzio"): passava 3600 s al motore, che allocava ~635 MB e andava in crash.
  Ora usa il limite di 180 s; in caso di memoria insufficiente compare un messaggio.
- **Cancellazione delle operazioni**: i `catch (Exception)` non inghiottono più `CancellationException`.
- **FileProvider**: non è più esposta l'intera cartella cache.
- **CI**: il workflow del keystore non contiene più la password (usa il secret `KEYSTORE_PASSWORD`; artifact 1 giorno).
  Il vecchio keystore con password pubblica va considerato compromesso: generane uno nuovo e ruota i Secrets.

## 4. Grafica
Tema "Bronzo & Notte" (`ui/theme/Theme.kt`): palette completa Material 3 (prima i livelli di superficie erano i grigi
violacei di default), titoli con carattere a grazie, forme più morbide, card con sfondo sfumato e bordo sottile
(`ui/components/LuxCard.kt`), intestazione con logo e schermata corrente, barra di navigazione rifinita, finestra
di avvio scura (niente lampo bianco), nuova icona.

## 5. Suggerimenti non applicati
- Aggiungere nel PDF una dicitura che le indicazioni d'uso (es. "Trattamento Fasciale", "terapia vibroacustica") sono
  tradizionali/soggettive e non claim sanitari.
- Spezzare i file da oltre 3.000 righe, portare le stringhe in `strings.xml`, aggiungere test automatici in Gradle
  (il banco `validation/` è un primo passo).
