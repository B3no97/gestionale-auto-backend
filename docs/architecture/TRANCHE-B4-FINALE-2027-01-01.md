# VECTO — rapporto finale tranche B4

## Stato

B4 pubblicata sul branch della PR #161. La PR deve restare draft fino alla revisione Muse.
Nessun merge, deploy, accesso TiDB, reset, reimport o dato reale.

## ZIP batch riprendibile

- Mapping e repository per `importazioni_zip_batch` e `importazioni_zip_batch_voci`, usando esclusivamente tabelle/colonne/constraint già approvati in Tranche A.
- Archivio identificato da SHA-256 con vincolo univoco. La stessa identità archivio riprende il batch esistente.
- Lease token UUID con scadenza 3 minuti; acquisizione concorrente rifiutata con 409. Dopo interruzione, lease scaduto può essere riacquisito.
- Checkpoint univoco `(batch_id, percorso_entry)`. Le entry `COMPLETATA` e `IGNORATA` vengono saltate; `ERRORE` viene ritentata e il numero tentativi aumenta.
- Le entry XML valide passano al metodo di acquisizione singola già esistente e restano nella coda `DA_REVISIONARE`. Le entry con errore restano nel ledger batch e non generano record coda duplicati ai retry.
- Il client deve ripresentare lo stesso archivio a ogni ripresa: il coordinator non copia l'archivio in storage e il DB conserva il marcatore `reupload-required:<sha256>`. Questo evita nuovi oggetti storage e rende esplicito il requisito di ripresentazione.
- Endpoint: POST multipart `/api/amministrazione/importazioni/zip-batch`; GET batch `/api/amministrazione/importazioni/zip-batch/{id}`; GET entry `/api/amministrazione/importazioni/zip-batch/{id}/voci`.

## Orphan audit dry-run

- Mapping/repository per `importazioni_zip_orphan_scan`.
- Enumerazione read-only degli oggetti privati R2 con `ListObjectsV2`.
- Confronto con riferimenti `r2:` in `importazioni_documentali.percorso_storage`, `admin_documenti_allegati.percorso_storage` e `iva_prove_pagamento_documento.percorso_prova`.
- Report con conteggi, percorsi candidati, hash SHA-256, operatore e data; API POST `/api/amministrazione/importazioni/zip-orphan-scan` e GET storico.
- Nessun metodo di cancellazione è invocato. Se il provider R2 non è disponibile, l'endpoint restituisce 503 senza registrare una scansione.

## Chiusura residui B2/B3

- GET rettifiche per liquidazione.
- GET differimenti trimestrali.
- GET proposte F24 trimestrali per liquidazione.
- GET proposte F24 annuali per anno.
- Upload prova pagamento TD02/TD03 protetto da `Idempotency-Key` persistente. Payload idempotente comprende documento, data, riferimento e SHA-256 del file; retry uguale restituisce risposta memorizzata, payload diverso sulla stessa chiave 409.
- Evidenze margine con controllo semantico fail-closed: combinazioni cedente/provenienza non riconosciute o attestazioni prive di riferimenti coerenti mantengono `DA_VERIFICARE` e `validatoIl=null`. Nessuna promozione automatica.

## Inventario Hibernate ddl-auto

Inventario statico delle 23 entità con `@Table(schema="gestionale_auto")` e rischio/mitigazione in `DDL-AUDIT-LEGACY-2027-01-01.md`.
Non sono state rimosse annotazioni legacy: senza verifica read-only del catalogo reale e senza una matrice di bootstrap/relazioni su copia strutturale, la rimozione generalizzata non è sicura. Rischio deploy: Hibernate `ddl-auto=update` può qualificare un namespace diverso dal catalogo JDBC corrente e fallire bootstrap o tentare DDL non governato dal runner allowlistato. `LiquidazionePeriodicaIva` è il caso sensibile per le FK B3.
Mitigazione: inventario schema read-only, confronto mapping, prova isolata, rimozione selettiva in PR dedicata; nessun deploy se resta DDL inatteso.

## Test sintetici aggiunti

- `ImportazioniZipBatchJpaIntegrationTest`: dedup SHA-256 archivio, vincolo univoco `(batch_id, percorso_entry)`, lease scaduto e persistenza report orphan dry-run.
- `ImportazioneZipBatchServiceTest`: ripresa dopo lease scaduto, entry già completata saltata e nessun nuovo inserimento coda.
- `ImportazioneZipOrphanAuditServiceTest`: inventory R2 sintetico, riferimenti inclusi e zero invocazioni delete.
- `FiscaleAvanzatoIvaControllerHistoryTest`: mapping delle quattro GET di consultazione.
- `AccontiIvaControllerIdempotencyTest`: retry upload prova pagamento restituisce il risultato persistito; file differente con la stessa chiave genera 409.
- `RegimeIvaVeicoloEvidenceTest`: provenienza/cedente/attestazione coerenti e casi contraddittori fail-closed.
- Test H2 preesistenti di persistenza idempotenza, vincoli e proposte; la suite completa viene eseguita da CI sul commit finale.

## Residui e limiti

1. Il resume ZIP richiede che il chiamante ripresenti il file originale con lo stesso hash. Il file archivio non viene persistito nel bucket; se il client non lo conserva, il batch non è riprendibile.
2. Orphan audit copre il bucket documenti R2 e i riferimenti delle tre tabelle indicate: `importazioni_documentali`, `admin_documenti_allegati` e `iva_prove_pagamento_documento`. Non enumera il bucket Supabase legacy, bucket immagini pubbliche, filesystem temporaneo o oggetti esterni al prefisso `amministrazione/`.
3. L'audit produce candidati, non prova definitiva di orfanità: riferimenti in tabelle diverse dalle tre incluse potrebbero esistere. Nessuna cancellazione automatica.
4. Semantica margine è volutamente conservativa e basata su categorie/termini ammessi; casi documentali particolari devono restare da verificare finché un operatore non completa la valutazione.
5. Le 23 annotazioni legacy `schema="gestionale_auto"` restano un rischio pre-deploy; consultare la mitigazione documentata. Non sono state eseguite migration B4.

## Rollback

Rollback sorgente: revert dei commit B4 sul branch, senza toccare main. Nessun DDL B4 è stato eseguito. Le tabelle B4 esistono solo come schema approvato Tranche A; se Tranche A non è stata applicata nell'ambiente, i nuovi servizi devono restare non deployati. Se il runner Tranche A è stato eseguito, non eliminare le tabelle al rollback: lasciare i dati e gli oggetti additivi intatti, e disabilitare il rilascio del codice che li usa. Non effettuare rollback DDL automatici.

## Vincoli

Nessuna conferma massiva, liquidazione automatica, invio F24, pagamento, scrittura contabile, nuova variabile, nuovo schema, query hardcoded con catalogo, configurazione staging/seed/guard/workflow/TEST, intervento PR #86, accesso TiDB, Render, Vercel o merge main.
