# Tranche B3 — contratti API fiscali

Base: branch `release/allineamento-schema-core-2027-01-01`. Tutti gli endpoint sono sotto `/api/iva`, protetti da ruolo USER. `Idempotency-Key` è facoltativo: se assente il backend deriva una chiave deterministica dal payload e dall'ambito. Se fornito, deve essere riutilizzato identico per il retry della stessa operazione. Stessa chiave con payload differente: HTTP 409.

## Rettifica liquidazione

`POST /api/iva/liquidazioni-periodiche/{id}/rettifiche`

Header: `Idempotency-Key: <string>` (facoltativo).

Request:
```json
{ "motivo": "Rettifica motivata della liquidazione" }
```

Response:
```json
{
  "rettifiche": [{
    "id": 101, "liquidazioneId": 10, "versione": 2,
    "dal": "2026-01-01", "al": "2026-03-31",
    "creditoPrecedente": 0.00, "saldo": 150.00,
    "importoDaVersare": 150.00, "creditoDaRiportare": 0.00,
    "hashSnapshot": "<sha256>", "motivo": "Rettifica motivata",
    "creataDa": "operatore", "creataIl": "2027-01-01T10:00:00Z",
    "datiSnapshot": "<snapshot>"
  }]
}
```

Crea versioni append-only per la liquidazione confermata selezionata e periodi confermati successivi contigui da ricalcolare. Non sovrascrive le liquidazioni originali.

## Differimento trimestrale

`POST /api/iva/liquidazioni-periodiche/{id}/differimento`

Header: `Idempotency-Key` facoltativo. Nessun body.

Response: `id`, `liquidazioneId`, `liquidazioneRiscossioneId`, `anno`, `trimestre`, `importoPeriodo`, `importoRiportato`, `importoAggregato`, `importoDaVersare`, `stato`, `codiceTributo`, `scadenza`, `liquidazioniOrigine`, `hashSnapshot`, `creatoIl`.

Ammesso solo per liquidazione trimestrale confermata, Q1-Q3, configurazione trimestrale per opzione confermata. L'operazione materializza e aggrega i differimenti contigui, senza inviare o pagare F24.

## Riconciliazione annuale

`POST /api/iva/riconciliazioni-annuali`

Header: `Idempotency-Key` facoltativo.

Request:
```json
{
  "anno": 2026,
  "saldoDichiarazione": 250.00,
  "interessiDichiarazione": 2.50,
  "accontoDichiarato": 100.00,
  "versamentiPeriodiciDichiarati": 300.00,
  "riferimentoDichiarazione": "Dichiarazione IVA 2026",
  "hashDichiarazione": "<sha256-64-hex>",
  "motivo": "Riconciliazione verificata"
}
```

Response: `id`, `anno`, `saldoDichiarazione`, `interessiDichiarazione`, `accontoDichiarato`, `versamentiPeriodiciDichiarati`, `accontoF24Riconciliato`, `versamentiPeriodiciF24Riconciliati`, `riferimentoDichiarazione`, `hashDichiarazione`, `stato`, `motivoConferma`, `confermataDa`, `confermataIl`.

Una sola riconciliazione per anno. Richiede le liquidazioni annuali attese confermate e quadratura con movimenti F24 validati. Per regime per opzione gli interessi annuali devono essere espliciti; per art. 74 devono essere zero.

## Proposta saldo annuale 6099

`POST /api/iva/riconciliazioni-annuali/{anno}/f24-6099`

Header: `Idempotency-Key` facoltativo. Nessun body.

Response: `id`, `annoRiferimento`, `annoBaseCalcolo`, `codiceTributo` (= `6099`), `metodoCalcolo`, `baseCalcolo`, `percentualeCalcolo`, `importoProposto`, `importoGiaVersato`, `riferimentoProva`, `hashProva`, `scadenza`, `creataIl`.

## Proposta acconto annuale 6035

`POST /api/iva/f24/6035/proposta`

Header: `Idempotency-Key` facoltativo.

Request:
```json
{
  "annoRiferimento": 2026,
  "metodoCalcolo": "STORICO",
  "baseCalcolo": 280.00,
  "riferimentoProva": "Dichiarazione IVA 2025",
  "hashProva": "<sha256-64-hex>"
}
```

`metodoCalcolo`: `STORICO`, `PREVISIONALE`, `ANALITICO`. Response identica alla proposta 6099, con `codiceTributo=6035`. Il metodo storico per opzione usa saldo dichiarato meno interessi dichiarazione più acconto dichiarato e verifica l'hash. La percentuale proposta è 88% per storico/previsionale, 100% per analitico. Soglia minima legale 103,29 euro; pagamento parziale non rateizzabile blocca la nuova proposta.

## Proposta F24 trimestrale

`POST /api/iva/liquidazioni-periodiche/{id}/f24-proposta`

Header: `Idempotency-Key` facoltativo. Nessun body.

Response: `id`, `liquidazioneId`, `codiceTributo` (6031/6032/6033 o 6034 per regime speciale art. 74), `annoRiferimento`, `impostaBase`, `interessi`, `importoTotale`, `hashLiquidazione`, `creataIl`, `scadenza`, `acconto6035Applicato`.

Per opzione ex art. 7 il calcolo applica interessi dell'1% ai trimestri Q1-Q3. Il regime speciale art. 74 non applica l'1%; il Q4 usa 6034 e può sottrarre solo un acconto 6035 validato, unico e riconciliato per intero. Le scadenze sono spostate al primo giorno lavorativo successivo in caso di weekend o festività nazionali italiane.

## Errori

- 400: input mancante/non valido, chiave idempotenza non valida.
- 401/403: autenticazione o ruolo USER assente.
- 404: liquidazione non trovata.
- 409: liquidazione non confermata, periodo non contiguo, riconciliazione annuale già esistente, chiave idempotenza con payload differente, concorrenza, pagamento parziale/eccedente, capienza o quadratura F24 non verificata.
- 422: motivo mancante, importi/date/hash non validi.
- 503: repository/ledger proposte non disponibile.

Tutti gli endpoint F24 producono esclusivamente proposte/anteprime persistite. Nessun invio telematico, pagamento o contabilizzazione automatica.
