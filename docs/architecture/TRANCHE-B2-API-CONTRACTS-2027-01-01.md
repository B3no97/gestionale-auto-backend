# Tranche B2 — contratti API frontend

Questi contratti non eseguono registrazioni, liquidazioni o pagamenti fiscali automatici. La conferma della fattura resta singola.

## Regime IVA veicolo

### GET /api/iva/veicoli/{autoId}/regime
Risposta `RegimeIvaVeicoloResponse`: `id`, `autoId`, `targa`, `marca`, `modello`, `documentoAcquistoId`, `provenienzaAcquisto`, `trattamento`, `metodoMargine`, `statoVerifica`, `riferimentoDocumentale`, `noteVerifica`, `identitaVeicoloVerificata`, `provenienzaVerificata`, `mancataDetraibilitaDocumentata`, `tipologiaCedente`, `riferimentoProva`, `attestazione`, `validatoIl`, `modificatoIl`.

### PUT /api/iva/veicoli/{autoId}/regime
Payload: campi classificazione già previsti (`provenienzaAcquisto`, `trattamento`, `metodoMargine`, `statoVerifica`, `documentoAcquistoId`, `riferimentoDocumentale`, `noteVerifica`) e prove:
`identitaVeicoloVerificata`, `provenienzaVerificata`, `mancataDetraibilitaDocumentata` (boolean); `tipologiaCedente` (max 50); `riferimentoProva` (max 500); `attestazione` (max 1000).
Per trattamento `REGIME_MARGINE`, se anche una sola delle sei evidenze è assente/vuota, la risposta mantiene `statoVerifica=DA_VERIFICARE` e `validatoIl=null`. L'invio delle sei evidenze complete non promuove automaticamente lo stato: la validazione resta una scelta esplicita dell'operatore.

## Date registrazione IVA

### PUT /api/iva/revisione/documenti/{id}/conferma
Conferma singola esistente; payload mantiene `direzione`, `motivo`, `righe` e aggiunge `dataRicezione` e `dataCompetenzaDetrazione` (date ISO opzionali). La risposta contiene le proprietà `dataRicezione` e `dataCompetenzaDetrazione` in `registrazione`. Non usare endpoint di conferma massiva.

## Riconciliazione acconto TD02/TD03

### POST /api/iva/acconti/riconciliazioni
Header obbligatorio: `Idempotency-Key` (1–128 caratteri).
Payload:
```json
{
  "registrazioneAccontoId": 123,
  "rigaAccontoId": 456,
  "registrazioneFinaleId": 789,
  "rigaFinaleId": 987,
  "veicoloId": 42,
  "imponibile": 100.00,
  "imposta": 22.00
}
```
Risposta 201 `RiconciliazioneAccontoIvaResponse`: `id`, `registrazioneAccontoId`, `rigaAccontoId`, `registrazioneFinaleId`, `rigaFinaleId`, `veicoloId`, `imponibile`, `imposta`, `creataIl`.
Controlli: origine TD02/TD03 validata; fattura finale TD01/TD24/TD25 validata; prova pagamento presente; righe della stessa aliquota/Natura; veicolo verificato e regime validato; riferimento XML fattura collegata e storno negativo verificabile; quadratura XML coerente; importi entro la capienza residua dell'acconto. La stessa coppia riga-acconto/riga-finale non può essere inserita due volte.
Errori: 400 chiave idempotenza mancante/non valida; 404 registrazione/riga assente; 409 conflitto, duplicato, prova mancante, XML non quadrato, stato non valido o sovra-allocazione; retry con stessa chiave/payload restituisce la risposta memorizzata.

## Prove pagamento acconto

### POST /api/iva/acconti/documenti/{documentoId}/prove-pagamento
Content-Type `multipart/form-data`; parti `dataPagamento` (ISO date), `riferimentoTransazione` (max 160), `file` (PDF/XML supportato da StorageDocumentiService).
Risposta 201 `ProvaPagamentoDocumentoResponse`: `id`, `documentoId`, `dataPagamento`, `riferimentoTransazione`, `sha256Prova`, `operatore`, `creataIl`. Il percorso storage non è esposto.
Errori: 403 operatore non autenticato; 404 documento assente; 409 documento non TD02/TD03; 422 data/riferimento non valido; 400 file assente/non valido; 413 file oltre limite Storage.

### GET /api/iva/acconti/documenti/{documentoId}/prove-pagamento
Restituisce la lista delle prove in ordine data pagamento decrescente. 404 se il documento non esiste.

## Limiti
Nessun endpoint conferma massiva. La riconciliazione è un'allocazione proposta e tracciata, non genera scritture contabili né liquidazioni/F24.