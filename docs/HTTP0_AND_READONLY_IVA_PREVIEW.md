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
- `GET /api/iva/revisione/documenti?dal=YYYY-MM-DD&al=YYYY-MM-DD`: restituisce le proposte per riga; l'anteprima economica Q3-DELEGATO-7 assegna una categoria primaria disgiunta al documento usando identità del fornitore e insieme delle descrizioni; le aliquote/Nature restano attribuite separatamente alle righe e ai riepiloghi IVA. Le regole ATTIVE/approvate sono applicate una sola volta sul documento. Conflitti tra pattern specifici generano eccezione e non una classificazione arbitraria. Gli importi dei riepiloghi vengono ripartiti proporzionalmente sulle righe con residuo assegnato all'ultima riga, preservando il totale al centesimo. I totali documento sono esposti soltanto a livello globale, mai attribuiti a un gruppo di categoria.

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


## Classificazione economica per riga (API 2026-12-27.10)

- La quadratura IVA versione 4 attribuisce `DatiCassaPrevidenziale` al gruppo AliquotaIVA/Natura; la cassa viene aggiunta solo quando il confronto dettaglio + spese accessorie non la contiene già. Aliquota mancante, Natura mancante con aliquota zero, importo non numerico o componente duplicata producono eccezione bloccante. Parser iniziale e rianalisi snapshot condividono la stessa semantica e espongono le componenti di cassa senza duplicarle nel totale documento.
- La rianalisi distingue `differenzeReali` (variazioni sostanziali), `rumoreTecnico` (ordine/formato/default), `snapshotObsoleti` (versioni parser/rianalisi) e `snapshotDaAggiornare` (scritture tecniche/semantiche). Questi conteggi non sono sinonimi.

- Ogni DettaglioLinee abbinata a DatiRiepilogo per aliquota/Natura diventa una riga economica distinta. P.IVA controparte, descrizione normalizzata, categoria, trattamento proposto ed effetto credito restano campi separati.
- Soltanto regole in stato `ATTIVA` possono fornire un override di categoria; il match usa P.IVA quando valorizzata, direzione, Natura e descrizione normalizzata. Match multipli discordanti non vengono applicati.
- Ricambi/riparazioni rimangono categoria economica anche senza collegamento stock; il collegamento mancante produce eccezione e credito sospeso. Pratiche senza ruolo attribuibile restano pratiche con eccezione. Additivi/AdBlue/lubrificanti non vengono classificati come carburante.
- Totali per categoria non duplicano il totale fattura. Il totale documento è contato una sola volta per ID a livello complessivo; imponibile/IVA sono attribuiti alle righe e riconciliati ai riepiloghi sorgente.
- Audit revisione espone separatamente documenti elaborati, coerenti e con anomalie. La rianalisi completata non viene presentata come prova di quadratura.
- Tutto resta read-only: nessuna classificazione fiscale, detrazione, liquidazione o scrittura viene applicata.
