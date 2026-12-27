# API archiviazione logica documenti importati

## Principi

- L'archiviazione è soft: `admin_documenti.stato=ARCHIVIATO`, audit append-only nel JSON `dati_estratti` e stato coda `ARCHIVIATA`.
- Nessun `DELETE` di documenti, allegati o storage; nessun cascade su IVA, margine, prima nota o partite.
- L'operazione è consentita soltanto se esiste una coda `REGISTRATA` collegata al documento. I documenti preesistenti senza coda sono esclusi.
- Bloccanti: registrazione IVA non stornata, operazione margine non stornata, qualunque prima nota collegata, revisione IVA `CONFERMATA_STAGING`, automazione contabile presente in stato diverso da `IN_ATTESA` e snapshot illeggibile.
- La data di scadenza del documento resta un fatto documentale; non prova un residuo finanziario. Le partite e i pagamenti persistenti non sono ancora implementati.

## Endpoint

### Preview
`POST /api/amministrazione/documenti/archiviazione/anteprima`

Body: `{ "documentoIds": [1,2,...] }`

Restituisce token SHA-256 legato a ID, stato, `modificatoIl` e collegamenti coda, righe con identificativi, hash, controparte, totale, allegati conservati e motivi di blocco. Limite 100 ID.

### Execute
`POST /api/amministrazione/documenti/archiviazione/esegui`

Body: `{ "documentoIds": [...], "tokenAnteprima": "...", "motivo": "..." }`

Se il token non corrisponde alla preview corrente, restituisce 409 e non scrive. Ogni documento viene elaborato in una transazione separata; un collegamento fiscale/contabile comparso nel frattempo blocca solo quel documento. Retry di batch interamente riuscito è idempotente.

### Restore
`POST /api/amministrazione/documenti/{id}/ripristina`

Body: `{ "motivo": "...", "versioneAttesa": 123456789 }`

Richiede documento archiviato, audit valido, versione corrente e coda collegata in stato `ARCHIVIATA`. Blocca se nel frattempo sono comparsi collegamenti fiscali/contabili.

### Errori/metadati coda
`POST /api/amministrazione/importazioni/errori/archivia`

Body: `{ "importazioneIds": [...], "motivo": "..." }`

Endpoint separato: accetta solo elementi `ERRORE`; conserva il messaggio originale e aggiunge utente, data e motivo nel campo errore. Non tocca documenti né file.

## Hash e reimport

`CodaImportazioniService` ignora nel controllo duplicati le righe `ARCHIVIATA`. Un hash ancora presente in una riga attiva continua a impedire duplicati; dopo archiviazione della riga collegata al documento, lo stesso contenuto può essere acquisito nuovamente.

## Limiti legacy

Le righe di coda legacy non contengono un ID batch ZIP esplicito. Non è lecito inventare la provenienza ZIP a posteriori. La selezione corrente è per ID documento e collegamento coda registrato; prima di eseguire il batch Muse deve verificare gli identificativi e gli hash mostrati nella preview. Errori/metadati sono una selezione separata. Le anagrafiche non vengono cancellate o archiviate automaticamente.
