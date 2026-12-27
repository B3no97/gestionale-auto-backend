# Approvazione anteprima aggregata IVA — API .19

## Principi di sicurezza

- Nessuna nuova tabella o migrazione: il verbale di approvazione e la sua cronologia sono salvati come metadati JSON nello snapshot dei soli documenti inclusi.
- Il contenuto fiscale originario resta parte dello snapshot; l'hash SHA-256 esclude esclusivamente i metadati approvazioneAggregataIva, auditApprovazioneAggregataIva e il flag legacy liquidazioneAggregataApprovata.
- Il perimetro è costituito da tutti i documenti del periodo che contengono riepiloghiIva o riepiloghiIvaManuali. Gli ID richiesti devono coincidere esattamente con l'insieme calcolato dal backend.
- L'approvazione è limitata a periodo, ID, hash, utente e scadenza (5–1440 minuti). È revocabile. Qualunque modifica, inserimento o rimozione di un documento nel periodo invalida l'intero perimetro.
- La validazione IVA e la creazione/conferma della liquidazione ricalcolano l'hash corrente e verificano che tutti i documenti del periodo condividano lo stesso approval ID, hash e scadenza attiva.
- L'endpoint di approvazione è disabilitato per default e richiede entrambi i flag vecto.iva.aggregate-approval.enabled=true e vecto.environment.isolated=true. Il secondo flag è un'attestazione esplicita che il backend è collegato a un database isolato; abilitarli solo dopo collaudo H2. La UI disabilita il comando se il backend non dichiara abilitata=true.
- Nessun endpoint di approvazione valida registrazioni, classifica righe o crea liquidazioni.

## Route

### Preview e stato

GET /api/iva/revisione/anteprima-aggregata/approvazione?dal=YYYY-MM-DD&al=YYYY-MM-DD

Restituisce documentoIds, conteggio, snapshotHash, stato per documento, scadenze e flag abilitata. Nessuna scrittura.

### Approva

POST /api/iva/revisione/anteprima-aggregata/approvazione

Body JSON:

{"dal":"2026-07-01","al":"2026-09-30","documentoIds":[101,102],"snapshotHash":"<sha256-returned-by-preview>","ttlMinuti":60,"motivo":"Approvazione esplicita del prospetto verificato"}

Richiede utente admin, ambiente abilitato, hash e insieme ID correnti esatti. Il backend blocca in caso di hash obsoleto o di inserimento/rimozione di documenti tra preview e approvazione.

### Revoca

POST /api/iva/revisione/anteprima-aggregata/approvazione/{approvalId}/revoca

Body: { motivo: ... }. La revoca è audita e rimuove l'autorizzazione per tutti i documenti dello scope.

## Cleanup TEST

- GET /api/iva/documenti/test/cleanup/anteprima: conteggi per documento, registrazioni, movimenti margine e prima nota; elenca ID eleggibili/bloccati/già archiviati e restituisce hash.
- POST /api/iva/documenti/test/cleanup: archivia solo gli ID eleggibili della preview con hash identico. I documenti con collegamenti attivi restano intatti; nessuna cancellazione fisica.
- POST /api/iva/documenti/{id}/ripristina-test: ripristina lo stato precedente all'archiviazione conservando audit.
- Prefisso TEST- nel numero o nella descrizione obbligatorio. Motivazione obbligatoria. Il batch non esegue scritture se gli ID o l'hash differiscono dall'anteprima.

## Verifiche automatiche

ApprovazioneAggregataIvaServiceTest copre perimetro, hash, cambio documento, scadenza, revoca. ApprovazioneAggregataIvaControllerTest verifica il contratto HTTP. IvaCollaudoTestE2EIntegrationTest esercita i servizi reali su H2: approvazione esplicita prima della validazione, nuova approvazione dopo aggiunta documento, gate, registri, margine, liquidazione, F24 e cleanup TEST con anteprima/hash/ripristino. La transazione H2 è annullata e i conteggi sono verificati a zero dopo il test.

## Deploy e produzione

La Pages staging continua a puntare a https://gestionale-auto-backend.onrender.com/api (backend condiviso/produzione). Perciò entrambi i flag restano false e la UI mostra il blocco ambiente. Non eseguire approvazioni o cleanup su dati condivisi finché non è stato predisposto e verificato un backend/database isolato. Nessun accesso TiDB, modifica schema, classificazione o validazione di fatture reali in questo lavoro.