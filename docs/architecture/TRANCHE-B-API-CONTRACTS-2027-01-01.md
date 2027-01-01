# VECTO — contratti API consolidati tranche B1–B4

Base tecnica: PR #161, branch `release/allineamento-schema-core-2027-01-01`.
Tutti gli endpoint richiedono autenticazione/ruolo USER dove indicato dal controller. Date ISO-8601; importi decimali con due cifre. Nessun endpoint esegue invio F24, pagamento, contabilizzazione o conferma massiva.

## B1 — idempotenza e conferma singola

### Conferma singola documento IVA
`PUT /api/iva/revisione/documenti/{id}/conferma`

Header: quelli del flusso esistente; nessun header nuovo obbligatorio.

Request: payload esistente `direzione`, `motivo`, `righe`, con `dataRicezione` e `dataCompetenzaDetrazione` opzionali in formato `YYYY-MM-DD`.

Response: oggetto esistente con `registrazione.dataRicezione` e `registrazione.dataCompetenzaDetrazione`.

La conferma resta singola. Non utilizzare endpoint di conferma massiva.

## B2 — regime margine e TD02/TD03

### Regime IVA veicolo
- `GET /api/iva/veicoli/{autoId}/regime`
- `PUT /api/iva/veicoli/{autoId}/regime`

Payload PUT: `provenienzaAcquisto`, `trattamento`, `metodoMargine`, `statoVerifica`, `documentoAcquistoId`, `riferimentoDocumentale`, `noteVerifica`, `identitaVeicoloVerificata`, `provenienzaVerificata`, `mancataDetraibilitaDocumentata`, `tipologiaCedente`, `riferimentoProva`, `attestazione`.

Response GET/PUT: `RegimeIvaVeicoloResponse`, con i campi sopra e `validatoIl`, `modificatoIl`.

Per `REGIME_MARGINE`, tutte le sei evidenze devono essere complete e semanticamente coerenti. In caso contrario lo stato viene forzato a `DA_VERIFICARE` e `validatoIl=null`. Le evidenze non validano automaticamente il veicolo.

### Riconciliazione acconto
`POST /api/iva/acconti/riconciliazioni`

Header obbligatorio: `Idempotency-Key` (1–128 caratteri).

Payload: `registrazioneAccontoId`, `rigaAccontoId`, `registrazioneFinaleId`, `rigaFinaleId`, `veicoloId`, `imponibile`, `imposta`.

Response 201: `RiconciliazioneAccontoIvaResponse` con ID registrazioni/righe, veicolo, imponibile, imposta e timestamp.

### Prova pagamento
`POST /api/iva/acconti/documenti/{documentoId}/prove-pagamento`

Header obbligatorio: `Idempotency-Key`. Content-Type `multipart/form-data`; parti `dataPagamento`, `riferimentoTransazione`, `file`. La chiave viene legata a documento, data, riferimento e SHA-256 del file. Retry identico restituisce la risposta memorizzata; stessa chiave con payload diverso restituisce 409.

Response 201: `ProvaPagamentoDocumentoResponse` con `id`, `documentoId`, `dataPagamento`, `riferimentoTransazione`, `sha256Prova`, `operatore`, `creataIl`. Il percorso storage non viene esposto.

`GET /api/iva/acconti/documenti/{documentoId}/prove-pagamento` restituisce le prove ordinate per data decrescente.

## B3 — liquidazioni, differimenti e F24

Header per i POST: `Idempotency-Key` facoltativo; se assente il backend deriva una chiave deterministica. Retry identico restituisce il risultato; payload differente sulla stessa chiave restituisce 409.

### Rettifica versionata
`POST /api/iva/liquidazioni-periodiche/{id}/rettifiche`

Request: `{"motivo":"Motivo documentato" }`.

Response: `RettificheLiquidazioneIvaResponse` con le versioni create, ciascuna con ID liquidazione, versione, periodo, saldi, hash snapshot, motivo, operatore e data. Solo liquidazioni confermate; versioni append-only.

### Consultazione rettifiche (B4)
`GET /api/iva/liquidazioni-periodiche/{id}/rettifiche`

Response: array `LiquidazioneRettificaIvaResponse`, ordinato per versione crescente.

### Differimento
`POST /api/iva/liquidazioni-periodiche/{id}/differimento`

Nessun body. Response `DifferimentoIvaResponse`: origine/riscossione, anno, trimestre, importi, stato, tributo, scadenza, liquidazioni origine e hash.

### Consultazione differimenti (B4)
`GET /api/iva/differimenti`

Response: array `DifferimentoIvaResponse`, ordinato per anno/trimestre decrescente.

### Riconciliazione annuale
`POST /api/iva/riconciliazioni-annuali`

Request: `anno`, `saldoDichiarazione`, `interessiDichiarazione`, `accontoDichiarato`, `versamentiPeriodiciDichiarati`, `riferimentoDichiarazione`, `hashDichiarazione`, `motivo`.

Response `RiconciliazioneAnnualeIvaResponse`. Unica per anno; richiede liquidazioni attese confermate e quadratura con F24 validati.

### Proposta 6099
`POST /api/iva/riconciliazioni-annuali/{anno}/f24-6099`

Nessun body. Response `PropostaF24AnnualeIvaResponse`.

### Proposta acconto 6035
`POST /api/iva/f24/6035/proposta`

Request: `annoRiferimento`, `metodoCalcolo` (`STORICO`, `PREVISIONALE`, `ANALITICO`), `baseCalcolo`, `riferimentoProva`, `hashProva`.

Response `PropostaF24AnnualeIvaResponse`.

### Proposta trimestrale
`POST /api/iva/liquidazioni-periodiche/{id}/f24-proposta`

Nessun body. Response `PropostaF24IvaResponse`, inclusi `scadenza` e `acconto6035Applicato`.

### Consultazione proposte (B4)
- `GET /api/iva/liquidazioni-periodiche/{id}/f24-proposte` → array `PropostaF24IvaResponse`.
- `GET /api/iva/riconciliazioni-annuali/{anno}/f24-proposte` → array `PropostaF24AnnualeIvaResponse`.

## B4 — ZIP riprendibile e orphan audit

### Batch ZIP
`POST /api/amministrazione/importazioni/zip-batch`

Content-Type `multipart/form-data`; parte `file` (archivio ZIP). L'hash SHA-256 dell'archivio identifica univocamente il batch. Dopo un'interruzione il client ripresenta lo stesso ZIP; le entry `COMPLETATA`/`IGNORATA` sono saltate, le entry `ERRORE` ritentate. Lease di 3 minuti con token e checkpoint per percorso entry.

Response 202: `batchId`, `hashArchivio`, `stato`, `vociTotali`, `completate`, `errori`, `revisioneManualeRichiesta=true`.

`GET /api/amministrazione/importazioni/zip-batch/{id}` restituisce `batchId`, `hashArchivio`, `stato`, conteggi, `leaseScadeIl`, `ultimoErrore`.

`GET /api/amministrazione/importazioni/zip-batch/{id}/voci` restituisce l'array `ImportazioneZipBatchVoceResponse` con `percorsoEntry`, `sha256Entry`, `stato`, `importazioneId`, `errore`, `tentativi` e timestamp; consente di riprendere solo le entry `ERRORE` e consultare quelle già completate.

Le entry valide vengono inserite nella coda esistente `DA_REVISIONARE`; nessuna conferma automatica o massiva. Il file ZIP deve essere ripresentato al retry: non viene archiviato in storage dal coordinator.

### Orphan audit dry-run
`POST /api/amministrazione/importazioni/zip-orphan-scan` senza body: enumera gli oggetti privati R2 e confronta i riferimenti `r2:` in `importazioni_documentali.percorso_storage`, `admin_documenti_allegati.percorso_storage` e `iva_prove_pagamento_documento.percorso_prova`.

Response `OrphanScanResponse`: ID scan, conteggi, percorsi candidati e `cancellazioniEseguite=false`. Se il provider R2 non è disponibile restituisce 503 e non registra una scansione.

`GET /api/amministrazione/importazioni/zip-orphan-scan` restituisce i report storici. Non viene invocata alcuna API di delete.

## Errori comuni

- 400: input, ZIP o header non validi.
- 401/403: autenticazione/ruolo mancante.
- 404: risorsa non trovata.
- 409: chiave idempotenza con payload diverso, lease attivo, conflitto di stato, duplicato o quadratura non verificata.
- 413: archivio/file oltre i limiti.
- 422: evidenze/date/importi semanticamente non validi.
- 503: provider/repository necessario non disponibile.

Nessuna API B1–B4 conferma massivamente documenti, liquida automaticamente, paga F24, invia telematicamente o contabilizza automaticamente.
