# Protocollo di validazione su campane reali

Obiettivo: dimostrare che le **misure** sono corrette e che i **punteggi** corrispondono a una qualità riconosciuta.

## A. Misure (T20/RT60/EDT, frequenza, battimento, HNR)
1. Registra 10–20 campane con l'app e salva i WAV (cartella `audio/`, o dal backup ZIP).
2. Analizza gli stessi WAV con software di riferimento (REW per T20/T30/EDT con Schroeder, Sonic Visualiser o Audacity
   per frequenze e parziali) e annota gli scarti. Tolleranza suggerita: RT60 ±5 %, frequenza ±1 cent.
3. **Ripetibilità**: 10–20 misure di fila della stessa campana, stesso ambiente → deviazione standard del punteggio totale.
   Se supera ±3 punti, scrivi l'incertezza sul certificato.
4. **Riproducibilità**: stessa campana con telefoni, distanze e stanze diverse → quanto pesa il microfono.

## B. Punteggi
1. Campione di almeno 30–50 campane, dalle scadenti alle eccellenti, misurate allo stesso modo (stesso livello di rigore).
2. Giudizio alla cieca di 3 o più esperti sugli stessi criteri (sustain, purezza, intonazione, battimento, potenza).
   Misura l'accordo tra loro: se è basso non esiste un "vero" a cui tarare.
3. Correlazione (Spearman) punteggio app ↔ giudizio medio; regola soglie e pesi su metà delle campane e verifica sull'altra metà.
4. Controlla la distribuzione: se quasi tutto cade in 70–85 il punteggio non distingue; valuta un punteggio per percentile
   sul tuo archivio.
5. Sustain percepito: fai cronometrare a più persone il tempo fino a non sentire più il suono e confrontalo con T20/RT60.

## C. Dati da raccogliere per ricalibrare l'HNR
Esporta il CSV del catalogo (colonne `HNR_dB`, `Spectral_Flatness`, `Quality_Score`) e confronta con il giudizio degli ascoltatori:
le soglie 26/31/35 dB vanno spostate dove separano davvero le campane buone dalle altre.

## D. Dicitura consigliata sul certificato finché non è completato
"Valutazione acustica indicativa — algoritmo vX, livello di rigore, incertezza ±N punti."
