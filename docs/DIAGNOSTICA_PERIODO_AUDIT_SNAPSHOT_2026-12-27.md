# Diagnostica periodo, audit e snapshot IVA — 27/12/2026

## Ambito e limiti
Analisi del codice e fixture sintetiche. Non sono stati letti i documenti live, non è stata eseguita la rianalisi reale, non è stato interrogato o modificato TiDB e non sono state eseguite validazioni fiscali.

## Periodo fiscale
Il parser iniziale del parametro URL usava una regex con escaping doppio (`\\d` nel pattern effettivo), mentre gli altri punti usavano `\d`. Un URL valido poteva quindi essere scartato nella fase di inizializzazione e il servizio poteva leggere il valore obsoleto da localStorage. Il parametro URL è ora l'unica fonte di verità; localStorage resta solo fallback quando il parametro manca. La signal del periodo cambia in seguito all'emissione di `queryParamMap`, e date/etichetta/opzione selezionata derivano dalla stessa signal.

## Endpoint audit
- Controller backend: `GET /api/audit/anomalie?dal=YYYY-MM-DD&al=YYYY-MM-DD`.
- Security: autenticazione JWT obbligatoria; la route non è pubblica.
- Frontend: base URL `https://gestionale-auto-backend.onrender.com/api` + `/audit/anomalie`; l'interceptor JWT aggiunge il Bearer token.
- La workflow Backend CI esegue `mvn verify`; non contiene un job di deploy Render. Il merge su GitHub non prova quindi che Render abbia già attivato il nuovo artefatto.
- La risposta espone `versioneEndpoint=2026-12-27.2`; il frontend mostra versione e stato HTTP per distinguere backend non aggiornato, 401/403, 404 e problemi di rete/CORS.

## Preview parser e conteggio 50
Cause nel codice precedente:
1. `stale` in anteprima era impostato uguale al conteggio dei documenti da correggere, che comprendeva anche aggiornamenti tecnici; non misurava soltanto la versione parser obsoleta.
2. Il confronto dei riepiloghi IVA era posizionale: due array con le stesse righe in ordine diverso risultavano diversi.
3. Importi numerici erano già confrontati con `BigDecimal.compareTo`, quindi `22`, `22.0` e `22.00` erano equivalenti.
4. Campi testuali vuoti/nulli e spazi erano già in parte normalizzati; ora i riepiloghi sono confrontati come multinsieme deterministico, con normalizzazione di importi, codici e spazi.
5. Le versioni del parser, della rianalisi snapshot e del fingerprint non erano gestite come tre indicatori distinti. Ora entrambe le versioni parser/rianalisi sono controllate e il fingerprint è versionato.
6. Il fingerprint SHA-256 è calcolato esclusivamente sui campi dei riepiloghi IVA normalizzati e non include identificativi, anagrafiche o altri dati personali.

Il campo `stale` indica ora gli snapshot con parser o versione di rianalisi inferiore a 3. La risposta distingue `differenzeReali`, `rumoreTecnicoOrdinamentoFormatoDefault`, `hashMancantiODiversi` e `documentiDaAggiornare`. Il confronto non presume un valore predefinito per `EsigibilitaIVA`: se il campo è assente resta distinto da I/D/S, perché il campo è opzionale e non ha un default dichiarato nello schema.

## Fixture sintetica da 50 documenti
Il test genera 50 snapshot fittizi con:
- parser v2 e versione rianalisi precedente/assente;
- due riepiloghi IVA con ordine invertito;
- importi equivalenti rappresentati con scale diverse;
- XML sorgente sintetico senza controparte, targa, VIN, numeri fattura o dati personali.

Attese: 50 stale di versione, 0 differenze sostanziali, 50 casi di rumore tecnico, 50 fingerprint da creare; preview senza scritture; prima rianalisi tecnica aggiorna gli snapshot; seconda esecuzione trova 50 invariati e non produce altre scritture.

## Procedura dopo deploy
1. Verificare che il selettore mostri T3 2026 con date 01/07/2026–30/09/2026 e URL `?periodo=2026-T3`, anche se localStorage contiene T4 2027.
2. Aprire audit: risposta HTTP 200, `statoAudit=COMPLETATO`, `versioneEndpoint=2026-12-27.2`; 401 richiede login, 404 indica versione/route non aggiornata, 5xx richiede log backend.
3. Solo dopo autorizzazione separata e verifica umana, esaminare la preview parser. In questa attività non eseguire rianalisi reale.