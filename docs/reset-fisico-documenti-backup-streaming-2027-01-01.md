# Backup reset fisico — contratto streaming v2

## Perimetro
La route amministrativa resta `/api/amministrazione/reset-fisico-documenti/backup`. Accetta il token dell'anteprima corrente:

`GET /api/amministrazione/reset-fisico-documenti/backup?previewToken=<token>`

Per compatibilità con il frontend live precedente, `previewToken` è opzionale. Se omesso, il backend genera internamente un token HMAC a validità breve, legato all'admin autenticato e al fingerprint completo dei dati correnti, quindi applica gli stessi controlli di integrità e genera la prova di backup. L'autorizzazione admin resta obbligatoria e fail-closed: anonimi 401, utenti autenticati non-admin 403. Un token esplicito scaduto, alterato, appartenente a un altro admin o legato a dati cambiati viene rifiutato con diagnostica specifica.

La risposta è `application/zip`, `Cache-Control: private, no-store, max-age=0`, `Content-Disposition: attachment`. Il body è scritto con `StreamingResponseBody`; non viene costruito un byte[] contenente l'intero ZIP o un singolo originale.

## Header e prova
- `X-Vecto-Backup-Complete: streaming-manifest-v2` identifica il contratto, non è un booleano di completezza.
- `X-Vecto-Backup-Manifest: manifest.json` identifica il riepilogo finale.
- Non vengono emessi `Content-Length` né `X-Vecto-Backup-SHA256`: con risposta streaming la lunghezza e l'hash globale ZIP non sono noti prima dell'invio.
- `manifest.json` e `backup.json` contengono fingerprint, conteggi, hash SHA-256 di tutte le tabelle e di tutti gli originali inclusi (`hashOriginali`), hash dei snapshot equivalenti raggruppati (`hashSnapshot`) e gruppi eccezioni/bloccanti per tabella, categoria e stato. Gli ID e gli hash dei percorsi sono campionati e limitati; nessun percorso, nome originale o contenuto personale è esposto nel manifest.
- La prova HMAC è inserita come entry ZIP STORED `complete.marker` solo se tutte le verifiche sono complete e il fingerprint finale coincide con quello iniziale. Il marker contiene `VECTO-BACKUP-COMPLETE|<token>\n`. Il token è legato ad admin, fingerprint, scadenza e nonce; la prova server-side diventa valida solo dopo chiusura ZIP riuscita.
- `POST /api/amministrazione/reset-fisico-documenti/esegui` usa il campo JSON `backupProof` (sostituisce `backupSha256`). Il token non è l'hash globale dello ZIP.

## Struttura ZIP
- `tables/<tabella>.json`: snapshot JSON di ogni tabella; le tabelle non-documentali vengono serializzate con ResultSet/Jackson streaming.
- `files/<tabella>/<id>`: originali storage letti a chunk.
- `backup.json`: catalogo, fingerprint, conteggi, integrità tabelle e dettagli file limitati.
- `manifest.json`: riepilogo, conteggi e gruppi eccezioni/bloccanti.
- `complete.marker`: presente solo per backup completo.

## Criteri file
- Allegati amministrativi definitivi e prove pagamento: l'originale deve essere letto e hash-verificato; un duplicato equivalente è accettabile solo se un documento/allegato già incluso ha lo stesso SHA-256 verificato. Uno snapshot XML non sostituisce PDF o binari.
- Coda XML con percorso assente o originale non leggibile: eccezione per snapshot `xmlCompleto` strutturalmente completo e fingerprintato, negli stati errore/archiviata/registrata/review/ignorata. Il criterio è identico per anteprima, manifest e backup; non dipende dallo stato IGNORATA.
- Lo snapshot sostitutivo è limitato alle importazioni XML e non sostituisce allegati PDF/binari o prove di pagamento. Snapshot troncati/incompleti, hash discordanti senza equivalente affidabile e file unici restano bloccanti.
- Originale presente ma hash discordante, hash atteso non affidabile, file unico mancante/non leggibile senza equivalente verificato: bloccante. Uno snapshot DB non giustifica un originale presente con hash discordante.
- Snapshot mancante, vuoto o marcato troncato: bloccante.

## Streaming e timeout
- Storage legacy Supabase e R2 espongono InputStream; copia/hash a chunk da 8 KiB, flush progressivo almeno ogni 256 KiB e dopo entry.
- Tabelle DB non-documentali: query JDBC streaming; il fingerprint dati e quello delle tabelle preservate usano ResultSet streaming. Le tre tabelle di riferimenti file e `admin_documenti` restano materializzate in memoria per cross-reference, con i volumi correnti attesi (679 riferimenti / 106 documenti).
- Timeout Spring MVC async: 15 minuti. Timeout storage: read 5 minuti, call 10 minuti. Frontend: 12 minuti; verifica firma ZIP iniziale, EOCD finale e marker a chunk.
- Status 0, timeout, ZIP troncato e errori HTTP/server sono classificati con codici specifici lato frontend; nessun generico `0 Unknown`.

## Limiti residui
- La prova server-side resta in memoria nel processo Render per 30 minuti; le prove scadute vengono pulite a ogni registrazione e la mappa è limitata a 100 prove (in caso di pressione vengono evitate le più prossime alla scadenza). Restart o bilanciamento della richiesta `/esegui` su altra istanza può far rifiutare la prova e richiedere un nuovo download. Nessun reset può procedere senza prova presente e coerente.
- I limiti infrastrutturali hard del proxy/Render possono interrompere una risposta lunga anche con flush e timeout applicativi estesi; il frontend rileva ZIP incompleto e non abilita reset.
- Le righe di riferimenti file e `admin_documenti` sono caricate in memoria per cross-reference; i file originali e il resto delle tabelle non vengono materializzati come byte[]/liste complete.
