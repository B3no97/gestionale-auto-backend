# Scadenziario documentale — read model fase 1

## Contratto

Endpoint read-only: `GET /api/contabilita/scadenziario-documentale`.

La risposta combina esclusivamente:
- data documento, data scadenza, totale, valuta, stato e controparte da `admin_documenti`;
- identificativo e stato della prima nota direttamente collegata al documento;
- Dare/Avere delle sole righe del conto clienti/fornitori della scrittura collegata e della stessa anagrafica.

Non modifica dati, non crea partite e non interpreta date documento come date di pagamento.

## Semantica affidabilità

- `dataScadenza`: scadenza documentale dichiarata/persistita; null se assente.
- `totaleDocumento`: importo del documento, non residuo.
- `darePartitarioCollegato` / `averePartitarioCollegato`: valori delle righe di partitario della sola scrittura collegata, non saldo residuo.
- `residuoCerto=false`, `residuoIncerto=true`: il residuo individuale non è ricostruibile con le entità correnti.
- `statoPagamenti=NON_VERIFICABILI`: assenza di dominio incassi/pagamenti e riconciliazione; non equivale a pagamento non avvenuto.

Bozze e scritture annullate non contribuiscono agli importi collegati. Le scritture contabilizzate/stornate restano visibili come riferimento, senza attribuire loro l'effetto di un incasso o pagamento autonomo.

## Limiti e gate schema

Il backend attuale non ha entità per partite, scadenze rateali, incassi, pagamenti, allocazioni, riconciliazioni, insoluti o storni finanziari. Le informazioni pagamento presenti in `dati_estratti` sono uno snapshot del documento, non movimenti finanziari effettivi. Per un residuo certo serve un dominio persistente con allocazioni molti-a-molti tra movimenti finanziari e partite, audit/idempotenza e test di migrazione.

Questa PR non modifica schema, `ddl-auto`, dati o configurazione DB. Un'eventuale PR schema successiva deve restare non applicata fino ad autorizzazione esplicita del gate schema; nessuna migrazione di produzione e nessun accesso TiDB.
