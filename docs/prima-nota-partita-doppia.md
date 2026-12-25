# Contabilità VECTO – piano dei conti e prima nota

## Obiettivo di questa fase

Introdurre una base tecnica per la contabilità generale in partita doppia. Questa fase non configura ancora il piano dei conti ufficiale di M&C Auto e non genera automaticamente scritture dalle fatture o dalle registrazioni IVA.

## Modello

- `conti_contabili`: piano dei conti gerarchico, con codice, descrizione, classe, conto padre, stato attivo e indicazione di conto movimentabile.
- `prima_nota`: testata della scrittura con data, descrizione, documento collegato, origine, stato e utente.
- `prima_nota_righe`: righe Dare/Avere collegate a conti movimentabili. Ogni riga conserva anche codice e descrizione del conto al momento della scrittura, così una successiva modifica anagrafica non riscrive il dettaglio storico.

## Regole tecniche

1. Una riga può valorizzare Dare oppure Avere, mai entrambi.
2. Gli importi sono positivi e con massimo due decimali.
3. Una bozza può essere non quadrata; non può però essere contabilizzata finché il totale Dare non coincide con il totale Avere ed è maggiore di zero.
4. Le scritture contabilizzate non sono modificabili tramite le API di bozza.
5. Le chiavi di idempotenza permettono di evitare duplicazioni nelle future generazioni automatiche.
6. I conti padre sono raggruppamenti e non possono ricevere movimenti.
7. La classe di un conto già usato non può essere cambiata.

## API

- `GET /api/contabilita/conti`
- `POST /api/contabilita/conti`
- `PUT /api/contabilita/conti/{id}`
- `GET /api/contabilita/prima-nota`
- `GET /api/contabilita/prima-nota/{id}`
- `POST /api/contabilita/prima-nota/bozze`
- `PUT /api/contabilita/prima-nota/{id}`
- `POST /api/contabilita/prima-nota/{id}/contabilizza`

## Limiti da completare

Non sono ancora presenti periodi contabili aperti/chiusi, numerazione progressiva per esercizio, storno tramite scrittura inversa, bilancio di verifica, mastri, libro giornale, apertura/chiusura esercizio, automatismi di contabilizzazione delle fatture, pagamenti, IVA e regime del margine. Non utilizzare queste API come contabilità fiscale completa finché tali componenti non saranno implementate e verificate.


## Periodi contabili e report

La gestione dei periodi contabili è stata aggiunta come controllo obbligatorio per contabilizzare una scrittura:

- `periodi_contabili`: esercizi/periodi con date personalizzabili e stato aperto/chiuso.
- `periodi_contabili_eventi`: storico di creazione, chiusura e riapertura con utente e motivo.
- Non sono ammessi periodi sovrapposti.
- Non si contabilizzano scritture senza un periodo aperto che contenga la data.
- La chiusura è bloccata se restano bozze di prima nota nel periodo.
- Un periodo chiuso può essere riaperto con motivazione e tracciamento.

API aggiuntive:

- `GET /api/contabilita/periodi`
- `POST /api/contabilita/periodi`
- `POST /api/contabilita/periodi/{id}/chiudi`
- `POST /api/contabilita/periodi/{id}/riapri`
- `GET /api/contabilita/periodi/{id}/eventi`
- `GET /api/contabilita/bilancio-verifica?dal=YYYY-MM-DD&al=YYYY-MM-DD`
- `GET /api/contabilita/mastri/{contoId}?dal=YYYY-MM-DD&al=YYYY-MM-DD`

Il bilancio di verifica e i mastri includono esclusivamente scritture contabilizzate. Il saldo progressivo del mastro è esposto in Dare meno Avere. Non sono ancora implementati saldi iniziali, ratei/risconti, ammortamenti, chiusura conti economici o bilancio civilistico.
