# Reset fisico documenti — release 2026-12-29

## Perimetro e dipendenze verificate nel modello

Il reset elimina soltanto i record documentali e IVA selezionati dal servizio. Le tabelle master di veicoli, utenti, configurazioni e anagrafiche sono preservate.

| Tabella / modello | Collegamento | Trattamento |
|---|---|---|
| `admin_documenti` / `DocumentoAmministrativo` | `anagrafica_id` → `admin_anagrafiche.id`; `data_scadenza` è un campo del documento | Elimina i documenti; conserva le anagrafiche |
| `admin_documenti_allegati` / `AllegatoAmministrativo` | `documento_id` → documento; `percorso_storage` | Elimina record e, dopo commit, oggetti privati |
| `importazioni_documentali` / `ImportazioneDocumentale` | `documento_id` (ID applicativo), `percorso_storage`, SHA-256, stato e anteprima JSON | Elimina tutta la coda e gli XML archiviati |
| `iva_registrazioni` / `RegistrazioneIva` | One-to-one `documento_id` → documento | Elimina |
| `iva_registrazioni_righe` / `RigaRegistrazioneIva` | `registrazione_id` → registrazione | Elimina prima della testata |
| `iva_registrazioni_eventi` / `EventoRegistrazioneIva` | `registrazione_id` → registrazione | Elimina prima della testata |
| `iva_operazioni_margine` / `OperazioneMargineIva` | `documento_id` e `auto_id` | Bloccante: non cancellare movimenti di margine |
| `iva_operazioni_margine_eventi` | `operazione_id` → operazione margine | Bloccante |
| `iva_liquidazioni_periodiche` | Snapshot liquidazione IVA | Bloccante |
| `iva_liquidazioni_margine_globale` | Snapshot liquidazione margine globale | Bloccante |
| `iva_movimenti_f24` / `MovimentoF24` | `liquidazione_id` → liquidazione | Bloccante |
| `prima_nota` / `PrimaNota` | `documento_id`, `storno_di_id` (autorelazione) | Bloccante |
| `prima_nota_righe` / `RigaPrimaNota` | `prima_nota_id`, `conto_id`, `anagrafica_id` | Bloccante |
| `iva_esempi_apprendimento` | `documento_id` scalare nel modello | Bloccante se presente |
| `iva_regole_classificazione` | Regole globali/veicolo tramite `veicolo_id`; nessun FK documento nel modello | Conservate |
| `admin_anagrafiche` / `AnagraficaAmministrativa` | Riferita dai documenti e dalle righe prima nota | Conservate |
| `auto` / `Auto` | Riferita dalle operazioni margine e regole per veicolo | Conservate |

### Scadenze

Nel codice attuale lo scadenziario documentale è una proiezione costruita da `admin_documenti.data_scadenza` e dalle scritture prima nota; non esiste un'entità/tabella autonoma di scadenze generate da cancellare. L'anteprima riporta il conteggio dei documenti con data scadenza. La scansione FK dinamica blocca invece qualsiasi tabella figlia non prevista che contenga riferimenti effettivi ai record in reset.

Il servizio interroga le FK esportate dal database per tutte le tabelle da eliminare. Le dipendenze note sono riconosciute; ogni tabella figlia sconosciuta con righe collegate è segnalata come `FK_NON_GESTITA` e blocca il reset.

## API operative

Tutte le chiamate richiedono un bearer token valido.

1. Backup ZIP privato:
   `GET /api/amministrazione/reset-fisico-documenti/backup`
   È possibile aggiungere `?previewToken=<TOKEN>` se è già stata caricata una preview; in entrambi i casi il backup viene legato all'impronta completa dei dati correnti.
   - risposta `application/zip`, `Cache-Control: private, no-store`;
   - header `X-Vecto-Backup-SHA256`: impronta da conservare e inviare al passo 3;
   - header `X-Vecto-Backup-Complete`: deve essere `true`; se è `false`, il reset viene rifiutato;
   - `backup.json` contiene documenti, snapshot, coda, IVA, anagrafiche e manifest file;
   - gli allegati e gli XML vengono letti dallo storage privato server-side. File assenti/non leggibili o con SHA-256 non coincidente sono elencati nel manifest, senza URL pubblici. Lo ZIP resta scaricabile per diagnosi, ma il server non emette una prova backup valida e blocca il reset finché tutti i file con un percorso storage non risultano inclusi e verificati. Le righe di coda senza alcun `percorso_storage` sono marcate `NESSUN_FILE_STORAGE`: i relativi metadati sono nel JSON, ma non esiste un oggetto privato da esportare o cancellare.

2. Anteprima:
   `GET /api/amministrazione/reset-fisico-documenti/anteprima`
   Restituisce conteggi, stato e token HMAC-SHA256 valido 5 minuti, legato all'impronta dei dati e ai conteggi correnti.

3. Reset:
   `POST /api/amministrazione/reset-fisico-documenti/esegui`
   ```json
   {
     "conferma": "RESET FISICO DOCUMENTI",
     "previewToken": "<TOKEN>",
     "backupSha256": "<VALORE_HEADER_X-VECTO-BACKUP-SHA256>"
   }
   ```

4. Retry degli oggetti storage orfani, usando il token cifrato restituito dall'esito (non è un token HMAC):
   `POST /api/amministrazione/reset-fisico-documenti/retry-storage`
   ```json
   {
     "retryToken": "<RETRY_STORAGE_TOKEN>"
   }
   ```
   È possibile includere anche `paths` per controllare che coincidano con il token; il token cifrato contiene già i percorsi autorizzati e permette il recupero anche quando il processo è terminato prima di restituire la risposta.

Il token preview è HMAC-SHA256 basato sul valore esistente `JWT_SECRET`, con TTL 5 minuti, impronta delle righe documentali/IVA e conteggi. Nessuna nuova variabile o tabella è introdotta. Il download backup deve essere completato nella stessa istanza applicativa: la prova del backup è mantenuta in memoria per 30 minuti; dopo un riavvio è necessario scaricare nuovamente il backup.

## Ordine e garanzie

Ordine di cancellazione DB: eventi IVA → righe IVA → registrazioni IVA → allegati documentali → coda importazioni → documenti. La transazione usa isolamento serializzabile, ricontrolla conteggi e impronta prima delle DELETE e raccoglie i percorsi storage nella stessa transazione. La pulizia storage avviene solo dopo il commit.

Gli errori storage non annullano il commit DB: sono restituiti come orfani con token AES-GCM cifrato di retry valido 24 ore. Prima del commit viene scritto nei log strutturati l'evento `VECTO_DOCUMENT_RESET_STORAGE_PENDING` con operazione, numero oggetti, impronta dei percorsi e token AES-GCM cifrato per l'intero lotto; i percorsi privati non sono scritti nei log. Se il processo termina dopo il commit ma prima di restituire la risposta, verificare prima che i conteggi DB siano a zero e poi riutilizzare il solo token cifrato del log sull'endpoint `retry-storage`. Se i conteggi non sono zero, non cancellare gli oggetti: la transazione potrebbe essere stata annullata. Il retry verifica lato server che nessuna riga di `admin_documenti_allegati` o `importazioni_documentali` referenzi ancora il percorso: se una transazione è stata annullata e le righe sono rimaste, la cancellazione viene rifiutata. La cancellazione storage è idempotente per gli oggetti già assenti (HTTP 404). Una seconda esecuzione con nuova anteprima e nuovo backup a conteggi zero restituisce `NO_OP`.

L'audit applicativo viene scritto nei log strutturati con attore, conteggi, numero oggetti cancellati e numero orfani. Non viene ricreato alcun documento per scrivere l'audit.

## Limite autorizzativo e rischi

Il progetto non espone ancora un ruolo `ROLE_ADMIN` separato. Gli endpoint richiedono principal autenticato; frase esatta, preview HMAC e prova backup sono barriere aggiuntive, ma non costituiscono segregazione dei privilegi. Prima di abilitare l'operazione su produzione, limitare l'accesso tramite un ruolo/policy amministrativa reale o un controllo equivalente sul principal.

DB e storage non condividono una transazione distribuita: dopo il commit, un errore R2/Supabase lascia un oggetto orfano da ritentare con il token. Il backup deve essere scaricato e conservato fuori dal servizio prima di procedere. Se l'export segnala file mancanti/non leggibili o hash non coincidenti, il reset è bloccato lato server: l'operatore deve risolvere la copia e generare un nuovo backup completo.

**Rollback:** prima del commit SQL, un errore annulla la transazione e i record restano presenti; verificare i conteggi prima di usare un token di recupero storage scritto nel log. Dopo il commit non esiste un endpoint di ripristino automatico: il rollback richiede un ripristino controllato dei record dal backup JSON rispettando l'ordine FK inverso, seguito dal caricamento degli oggetti allegati/XML nello storage privato e dal ripristino dei relativi percorsi. Non usare il reimport ZIP come rollback: non ricostruisce snapshot, stati IVA e metadati originali. Il rollback del solo codice è un revert dei commit del branch e non ripristina dati già cancellati.

## Procedura Muse — solo dopo release verificata e autorizzazione di esecuzione separata

1. Autenticarsi con account abilitato e scaricare subito il backup ZIP; conservarlo fuori da VECTO.
2. Controllare manifest, hash e file mancanti/non leggibili/hash non coincidenti. Se ci sono file con percorso storage non inclusi o hash non coincidenti, fermarsi.
3. Chiamare l'anteprima e verificare conteggi attesi e zero bloccanti contabili/FK. Copiare il token preview e l'header SHA-256 del backup. Il server accetta il backup precedente solo se l'impronta dati è ancora identica.
4. Verificare esito e orfani storage; usare retry-storage con il token AES-GCM cifrato se necessario.
5. Richiamare anteprima e verificare conteggi documenti, allegati, coda e registrazioni IVA tutti a zero; anagrafiche/veicoli/utenti/configurazioni devono restare presenti.
6. Solo dopo un'autorizzazione separata e verifica backup, acquisire i tre ZIP con `POST /api/amministrazione/importazioni/acquisisci-zip` (multipart field `file`). Acquisizione crea elementi `DA_REVISIONARE`, non documenti confermati.
7. Verificare 155 elementi unici in coda, zero documenti nuovi e zero registrazioni IVA. La deduplicazione SHA-256 deve ridurre i duplicati previsti (inclusi i due XML duplicati del 1 aprile).
8. Confermare i documenti uno per volta, con decisione IVA esplicita nella normale procedura di conferma singola. Non usare endpoint di conferma massiva.

Questa release non esegue reset, import ZIP o conferme su produzione.


## Autorizzazione amministrativa — Fase B

Tutti gli endpoint operativi `/backup`, `/anteprima`, `/esegui` e `/retry-storage` richiedono un amministratore verificato server-side. Il controller applica `@PreAuthorize` tramite `ResetAdminAuthorizationService`: un principal autenticato generico non è sufficiente.

Il progetto non assegna attualmente `ROLE_ADMIN` nel modello `User` (gli account ordinari espongono `ROLE_USER`). La policy accetta:
- `ROLE_ADMIN` soltanto se l'account esiste ed è attivo nel database;
- in assenza del ruolo, esclusivamente l'username configurato nella proprietà già esistente `vecto.iva.regole.approvatore.username` / `VECTO_IVA_REGOLE_APPROVATORE_USERNAME`, verificato nuovamente contro la tabella `users` e gli stati enabled/non-expired/non-locked/non-expired credentials.

Valore vuoto, account non trovato o account disabilitato comportano diniego (fail-closed). Non è stata introdotta alcuna variabile ambiente o colonna. L'endpoint autenticato `GET /accesso` restituisce soltanto il booleano della capability per la UI; non concede privilegi. La UI non considera più automaticamente admin ogni utente autenticato: menu e route vengono mostrati solo dopo risposta positiva del backend.

Il token HMAC di anteprima include anche lo username dell'amministratore e non può essere riutilizzato da un altro account. La prova backup in memoria è anch'essa legata allo username oltre che al fingerprint e alla scadenza.
