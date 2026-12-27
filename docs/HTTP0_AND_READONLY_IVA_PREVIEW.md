# Audit protocolli IVA, HTTP 0 e anteprima economica read-only

## Distinzione dei protocolli

L'audit espone separatamente:
- `PROGRESSIVI_REGISTRI_IVA_IMPLEMENTATI`: stato funzione `IMPLEMENTATA`; riguarda i progressivi annuali distinti dei registri IVA.
- `PROTOCOLLI_IVA_STORICI_MANCANTI`: registrazioni in stato VALIDATA/CONTABILIZZATA prive di numero e modificate prima del rilascio (o con timestamp assente). Le bozze DA_VERIFICARE senza protocollo sono conteggiate a parte e non sono un errore. Non vengono numerate retroattivamente.
- `PROTOCOLLI_IVA_MANCANTI_POST_IMPLEMENTAZIONE`: registrazioni VALIDATE/CONTABILIZZATE prive di progressivo e modificate dopo il rilascio; è un'anomalia da correlare con build/runtime.
- `PROTOCOLLO_DOCUMENTALE_PROGRESSIVO_NON_IMPLEMENTATO`: protocollo generale dell'archivio documentale, distinto dai progressivi IVA e non coperto da questa funzione.

La data di cutoff del rilascio è esplicita nel servizio audit. Se il backend non è ancora stato aggiornato sul runtime, i conteggi successivi al cutoff vanno letti insieme a `/api/auth/version`, non interpretati come prova di corruzione.

## Endpoint leggeri

- `GET /api/auth/health`: prova soltanto che il processo Spring risponde. `database=NOT_CHECKED` è intenzionale: non apre connessioni DB.
- `GET /api/auth/version`: espone `apiVersion`, commit Render, service ID e deploy ID, senza interrogare repository.
- `GET /api/audit/anomalie?dal=YYYY-MM-DD&al=YYYY-MM-DD`: audit read-only, con provenienza build/runtime.
- `GET /api/iva/revisione/documenti?dal=YYYY-MM-DD&al=YYYY-MM-DD`: restituisce le proposte per riga; i nuovi campi `categoriaEconomicaSuggerita`, `certezzaCategoriaEconomica` e `tipologiaSpecialeDocumento` sono euristiche informative, non scritture.

## Interpretazione HTTP 0

HTTP 0 in Angular significa che il browser non ha ricevuto una risposta HTTP. Non distingue da solo CORS, preflight, timeout/rete, abort del browser, cold start o riavvio del servizio.

1. Se health e version falliscono entrambi, controllare origine CORS, DNS/rete, disponibilità Render e cold start.
2. Se health/version rispondono ma audit/revisione falliscono, controllare durata e log dell'endpoint specifico, pool DB, query e memoria.
3. Un errore 502/503/504 indica un problema gateway/servizio; verificare eventi di deploy/restart e log applicativi.
4. Un OOM va dichiarato solo con evidenza nei log/eventi o nel grafico memoria Render (ad esempio exit code 137 o OutOfMemoryError). HTTP 0 non basta.
5. Per il dominio GitHub Pages l'origine `https://b3no97.github.io` deve essere inclusa in `CORS_ALLOWED_ORIGINS` se la variabile Render sovrascrive il default applicativo.

Il frontend ritenta al massimo due volte le sole GET dopo status 0/502/503/504, con backoff 900 ms e 2600 ms. Nessuna POST/PUT/PATCH/DELETE viene ritentata.

## Riduzione del carico

- L'audit carica prima le registrazioni IVA del periodo e usa una mappa documento→registrazione, evitando la query `findByDocumentoId` ripetuta per ogni documento.
- Prima nota e operazioni margine vengono lette per periodo e per gli ID documento richiesti, non tramite scansione completa dello storico.
- La revisione carica i veicoli, gli ID veicolo, le regole IVA attive e la configurazione una volta per richiesta; le pagine DB sono portate da 5 a 50 elementi per ridurre round-trip.
- L'anteprima economica è calcolata in memoria nel frontend dai campi read-only restituiti dall'API. XML e valori confermati in staging restano separati; la detraibilità non confermata resta `Non determinata`.

## Limiti diagnostici

Il codice non può leggere i log privati, la memoria o gli eventi di Render. La causa effettiva di un incidente deve essere confermata confrontando timestamp della richiesta, Render Events/Logs/Metrics e la risposta dei due endpoint leggeri. La health probe non è un readiness check del database.
