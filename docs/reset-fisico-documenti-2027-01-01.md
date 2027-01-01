> **Aggiornamento streaming v2:** questo documento descrive il contratto precedente basato su ZIP in memoria e header `X-Vecto-Backup-SHA256`. Per il contratto corrente, che lo sostituisce (route invariata, query `previewToken`, marker `complete.marker`, campo POST `backupProof`), fare riferimento a [reset-fisico-documenti-backup-streaming-2027-01-01.md](reset-fisico-documenti-backup-streaming-2027-01-01.md). Non utilizzare più l'header SHA-256 globale o il campo `backupSha256` descritti sotto.

# Reset fisico documenti e IVA — perimetro ampliato 2027-01-01

## Stato e vincoli

Modifica preparata esclusivamente su `release/reset-ampliato-2027-01-01`, derivata dal main `79371c0b077e3800b066a4ce5808b9d234c1af83`. Non eseguire merge, reset, migrazioni, deploy o operazioni sui dati reali senza nuova autorizzazione esplicita. Nessuno schema, tabella, variabile ambiente o configurazione viene creato/modificato.

## Inventario: cancellazione fisica inclusa

Le tabelle sono interrogate nel catalogo JDBC corrente. Su MySQL/TiDB il servizio usa `Connection.getCatalog()` e quota gli identificatori; non assume `gestionale_auto` come catalogo. Il fallback `gestionale_auto` resta limitato ai test H2 legacy.

| Tabella | Motivo / relazione | Ordine |
|---|---|---|
| `iva_riconciliazioni_acconti` | Allocazioni TD02/TD03; riferimenti a righe registrazione | Prima delle righe IVA |
| `iva_prove_pagamento_documento` | Prove pagamento; file privato in `percorso_prova` | Prima dei documenti |
| `iva_operazioni_idempotenti` | Chiavi idempotenti IVA persistenti | Prima delle operazioni |
| `iva_registrazioni_eventi` | Audit registrazioni | Prima della testata |
| `iva_registrazioni_righe` | Righe IVA | Prima della testata |
| `iva_regimi_veicoli` | Regime/provenienza e prove fiscali collegate al veicolo e al documento di acquisto | Eliminata; `auto` resta |
| `iva_registrazioni` | Registrazione IVA collegata al documento | Prima dei documenti |
| `iva_operazioni_margine_eventi` | Audit operazioni margine | Prima delle operazioni |
| `iva_operazioni_margine` | Acquisti/vendite/spese margine collegati a documento e veicolo | Eliminata; `auto` resta |
| `iva_movimenti_f24` | Movimenti F24 collegati a liquidazioni | Prima delle liquidazioni |
| `iva_liquidazioni_rettifiche` | Rettifiche append-only liquidazioni | Prima delle liquidazioni |
| `iva_differimenti_trimestrali` | Differimenti/recuperi trimestrali | Prima delle liquidazioni |
| `iva_proposte_f24_annuali` | Proposte F24 annuali collegate a riconciliazione annuale | Prima della riconciliazione |
| `iva_proposte_f24` | Proposte F24 trimestrali collegate a liquidazione | Prima della liquidazione |
| `iva_riconciliazioni_annuali` | Riconciliazioni annuali | Prima delle dipendenze annuali |
| `iva_liquidazioni_margine_globale` | Liquidazioni margine globale | In ambito |
| `iva_liquidazioni_periodiche` | Liquidazioni periodiche IVA | Dopo movimenti/rettifiche/proposte/differimenti |
| `importazioni_zip_batch_voci` | Voci batch, FK a batch e coda | Prima di batch e coda |
| `importazioni_zip_batch` | Batch ZIP riprendibili | In ambito |
| `importazioni_zip_orphan_scan` | Audit scansioni orphan ZIP | In ambito; si eliminano i record/report |
| `iva_esempi_apprendimento` | Esempi sintetici collegati documentalmente | In ambito |
| `admin_documenti_allegati` | Allegati documentali e oggetti privati | Prima dei documenti |
| `importazioni_documentali` | Coda importazioni, tutti gli stati inclusi | Prima dei documenti |
| `admin_documenti` | Documenti amministrativi e snapshot | Ultimo tra i parent documentali |

Il servizio raccoglie i percorsi storage da `admin_documenti_allegati.percorso_storage`, `importazioni_documentali.percorso_storage` e `iva_prove_pagamento_documento.percorso_prova`. Gli oggetti vengono eliminati solo dopo il commit DB. I record orphan-scan sono inclusi nel backup e cancellati; gli oggetti già classificati come orfani non vengono cancellati in blocco perché non sono più associati a un record specifico e la scansione è un report, non un'autorizzazione di delete storage.

## Preservati ed esclusi

- **Preservati e verificati anche per hash contenuto:** `auto` (veicoli), `users`/`utenti`, `admin_anagrafiche` (incluse quelle sintetiche), `iva_configurazioni`, `iva_regole_classificazione`, `configurazioni`, `conti_contabili`, `causali_contabili`, `prima_nota`, `prima_nota_righe`.
- **Regimi veicolo:** `iva_regimi_veicoli` è eliminata perché contiene evidenze fiscali/documentali e FK al documento di acquisto; il veicolo in `auto` è preservato.
- **Prima nota:** resta fuori ambito; un collegamento effettivo a una riga da eliminare blocca il reset. La mera presenza di scritture scollegate non blocca.
- **Conti e causali:** preservati come master data. Nessuna cancellazione o modifica.
- **Configurazioni/regole IVA:** preservate. Nessuna cancellazione o modifica.
- **Periodi contabili/eventi:** preservati: non sono parte delle tabelle di allineamento documenti/IVA approvate dalla Tranche A e non sono una dipendenza FK dei record in reset.
- **Scadenze generate:** nessuna tabella autonoma prevista nel modello corrente; la data scadenza è un attributo del documento. Eventuali FK esterne effettive vengono rilevate dinamicamente e bloccano.
- Ogni FK verso una tabella in ambito viene ignorata come blocco quando la tabella figlia è anch'essa in ambito; ogni riferimento effettivo da tabella fuori ambito viene riportato con tabella, colonna FK e conteggio. Le tabelle fuori ambito non vengono cancellate.

Le tabelle approvate dalla Tranche A sono state ricontrollate rispetto a `V20270101_01__approved_schema_tranche_a.sql`: tutte le undici tabelle del DDL additivo sono incluse nel reset, salvo `iva_configurazioni` e le regole globali che sono configurazioni e restano preservate (non sono tabelle nuove della tranche). `iva_regimi_veicoli` è inclusa per la sua relazione al documento di acquisto e le prove di regime.

## Backup, token e anteprima

- `GET /api/amministrazione/reset-fisico-documenti/backup` genera ZIP privato `Cache-Control: private, no-store`, senza URL pubblici.
- `backup.json` contiene tutte le tabelle in ambito, le anagrafiche preservate, catalogo corrente, conteggi e manifest file. `integritaTabelle` riporta per ogni tabella stato, numero righe e SHA-256 del JSON serializzato. Tabelle assenti nel catalogo sono esplicite come `TABELLA_ASSENTE_NEL_CATALOGO`.
- Ogni file originale/allegato/prova pagamento ha stato, percorso privato, dimensione e SHA-256. Percorsi mancanti, oggetti illeggibili e hash discordanti sono espliciti e rendono `X-Vecto-Backup-Complete=false`. L'unica eccezione ammessa è una riga di coda senza oggetto storage (`NESSUN_FILE_STORAGE`), perché i metadati sono integralmente nello snapshot.
- `manifest.json` include SHA-256 del `backup.json`, numero tabelle incluse/attese, file inclusi/non inclusi e `backupCompleto`. L'header `X-Vecto-Backup-SHA256` è SHA-256 dell'intero ZIP.
- La prova backup è legata a username e fingerprint e dura 30 minuti in memoria. Dopo riavvio è necessario scaricare un nuovo backup.
- `GET /api/amministrazione/reset-fisico-documenti/anteprima` restituisce conteggi per ogni tabella in ambito e preservata, bloccanti reali, token HMAC-SHA256 di 5 minuti e username.
- `POST /esegui` richiede frase esatta `RESET FISICO DOCUMENTI`, preview token corrente e hash ZIP completo associato allo stesso username/fingerprint.
- La UI impone sequenza backup → anteprima → controllo → conferma; una nuova anteprima dopo che la preview è stata mostrata richiede nuovo backup.

## Esecuzione e recovery

La cancellazione usa transazione serializzabile, ricontrolla conteggi e fingerprint, applica ordine FK, verifica che tutte le tabelle in ambito siano a zero e confronta conteggi e hash delle tabelle preservate prima/dopo. Storage viene eliminato solo dopo commit. Orfani storage sono restituiti con token AES-GCM di retry 24 ore; il retry ricontrolla che il percorso non sia ancora referenziato. Una seconda esecuzione con nuova preview e backup, a tabelle in ambito già vuote, restituisce `NO_OP`.

Contratti endpoint invariati:
- `GET /accesso`, `GET /anteprima`, `GET /backup`, `POST /esegui`, `POST /retry-storage`.
- La forma dei parametri di esecuzione e retry non cambia.
- `conteggi` della preview è ampliato alle nuove tabelle e alle tabelle preservate.
- Manifest ZIP arricchito con hash/count per tabella e completezza globale; header SHA ZIP invariato.
- Nessuna route/guard frontend rimossa o indebolita; capability admin backend resta fail-closed.

## Procedura operativa Muse (solo dopo approvazione separata)

1. Verificare che backup ZIP sia completo, conservare ZIP fuori da VECTO e controllare tutti gli hash.
2. Generare anteprima dopo il backup; verificare i conteggi di ogni tabella, i dati preservati e i soli blocchi FK esterni.
3. Se esistono bloccanti, fermarsi e riportare tabella/FK/conteggio; non allargare automaticamente il perimetro.
4. Se non ci sono blocchi, eseguire con frase, token e hash ZIP. Verificare zero per tutte le tabelle in ambito, hash invariato per master data e report orfani storage.
5. Se ci sono orfani, eseguire retry con il token firmato; verificare lista residua vuota.
6. Ricaricare anteprima: tutte le tabelle in ambito devono essere a zero, preservati invariati.
7. Solo dopo reset verificato e autorizzazione separata, reimportare i tre ZIP: attesi 155 elementi unici in coda, zero documenti/registrazioni IVA automatici (confermare il comportamento tramite i test esistenti prima dell'operazione reale). Nessun reset/reimport è eseguito da questa release.

## Limiti

H2 verifica relazioni sintetiche, ordine FK, backup/hash, token e retry; non certifica da solo il DDL effettivo del catalogo TiDB né l'integrità reale dello storage privato. La prova backup è volatile in memoria e il database/storage non condividono transazione distribuita: se il processo si interrompe dopo commit, occorre usare il retry token emesso nei log, dopo aver verificato che il reset DB sia stato committato. Il restore non è automatizzato: richiede ripristino controllato dello snapshot e dei file privati. Nessun accesso TiDB/Render/VM è parte del task.
