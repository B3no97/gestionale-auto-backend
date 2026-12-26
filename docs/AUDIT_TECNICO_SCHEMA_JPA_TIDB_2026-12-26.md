# Audit tecnico schema TiDB e mapping JPA — VECTO

**Data:** 26 dicembre 2026  
**Repository:** `B3no97/gestionale-auto-backend`  
**Branch di riferimento del codice:** `main` (commit base `022c9895f3acc52ca6222d6a0f8065506f244f9f`)  
**Database esaminato:** `gestionale-auto-prod`  
**Tipo di attività:** sola lettura; nessuna modifica al database o al codice applicativo.

## 1. Perimetro e limiti

L'analisi confronta:
- l'inventario TiDB fornito il 26/12/2026: 28 tabelle base, 1 vista, 366 colonne, 80 vincoli e 111 righe di indici;
- i DDL `SHOW CREATE TABLE/VIEW` riportati nell'inventario;
- il codice Java presente su `main`, in particolare le entità JPA, repository e servizi;
- configurazione Spring/JPA, dipendenze Maven e workflow CI.

Non è stata aperta una connessione al database, non sono state lette righe applicative e non sono state eseguite query di scrittura. Non sono stati eseguiti test contro TiDB. Le conclusioni sul codice sono statiche e devono essere confermate con log SQL/runtime e, per i dati, con query read-only controllate.

## 2. Copertura delle entità

Nel codice sono presenti 27 entità JPA corrispondenti a 27 tabelle dell'inventario. La tabella `fatture` non ha una corrispondente entità JPA individuata su `main`: va trattata come tabella legacy/compatibilità finché non viene chiarito chi la legge o scrive. La vista `v_permute_complete` non è necessaria alle query attuali della repository permute, che esegue join native direttamente su `transazioni_permuta` e `auto`.

### 2.1 Entità per dominio

| Dominio | Entità JPA |
|---|---|
| Parco auto / vetrina | `Auto`, `AutoVetrina`, `AutoVetrinaImmagine`, `Movimento`, `TransazionePermuta` |
| Utenti | `User` |
| Amministrazione documentale | `AnagraficaAmministrativa`, `DocumentoAmministrativo`, `AllegatoAmministrativo`, `ImportazioneDocumentale` |
| Contabilità | `ContoContabile`, `CausaleContabile`, `RigaCausaleContabile`, `PrimaNota`, `RigaPrimaNota`, `PeriodoContabile`, `EventoPeriodoContabile` |
| IVA | `ConfigurazioneIva`, `RegimeIvaVeicolo`, `OperazioneMargineIva`, `EventoOperazioneMargineIva`, `RegistrazioneIva`, `RigaRegistrazioneIva`, `EventoRegistrazioneIva`, `LiquidazionePeriodicaIva`, `LiquidazioneMargineGlobale`, `MovimentoF24` |

### 2.2 Matrice entità → tabella

La colonna `schema` riporta il valore dichiarato nell'annotazione `@Table`; `—` significa che l'entità usa il catalogo/database predefinito della connessione.

| Entità Java | Tabella TiDB | `schema` dichiarato |
|---|---|---|
| `AnagraficaAmministrativa` | `admin_anagrafiche` | `gestionale_auto` |
| `DocumentoAmministrativo` | `admin_documenti` | `gestionale_auto` |
| `AllegatoAmministrativo` | `admin_documenti_allegati` | `gestionale_auto` |
| `ImportazioneDocumentale` | `importazioni_documentali` | `gestionale_auto` |
| `ContoContabile` | `conti_contabili` | `gestionale_auto` |
| `CausaleContabile` | `causali_contabili` | `gestionale_auto` |
| `RigaCausaleContabile` | `causali_contabili_righe` | `gestionale_auto` |
| `PrimaNota` | `prima_nota` | `gestionale_auto` |
| `RigaPrimaNota` | `prima_nota_righe` | `gestionale_auto` |
| `PeriodoContabile` | `periodi_contabili` | `gestionale_auto` |
| `EventoPeriodoContabile` | `periodi_contabili_eventi` | `gestionale_auto` |
| `ConfigurazioneIva` | `iva_configurazioni` | `gestionale_auto` |
| `RegimeIvaVeicolo` | `iva_regimi_veicoli` | `gestionale_auto` |
| `OperazioneMargineIva` | `iva_operazioni_margine` | `gestionale_auto` |
| `EventoOperazioneMargineIva` | `iva_operazioni_margine_eventi` | `gestionale_auto` |
| `RegistrazioneIva` | `iva_registrazioni` | `gestionale_auto` |
| `RigaRegistrazioneIva` | `iva_registrazioni_righe` | `gestionale_auto` |
| `EventoRegistrazioneIva` | `iva_registrazioni_eventi` | `gestionale_auto` |
| `LiquidazionePeriodicaIva` | `iva_liquidazioni_periodiche` | `gestionale_auto` |
| `LiquidazioneMargineGlobale` | `iva_liquidazioni_margine_globale` | `gestionale_auto` |
| `MovimentoF24` | `iva_movimenti_f24` | `gestionale_auto` |
| `Auto` | `auto` | `gestionale_auto` |
| `User` | `users` | `gestionale_auto` |
| `AutoVetrina` | `auto_vetrina` | — |
| `AutoVetrinaImmagine` | `auto_vetrina_immagini` | — |
| `Movimento` | `movimenti_veicolo` | — |
| `TransazionePermuta` | `transazioni_permuta` | — |

Quindi 23 entità dichiarano `schema = "gestionale_auto"` e 4 non dichiarano schema. Questa matrice descrive il mapping sorgente, non prova il namespace effettivamente usato dalle query SQL a runtime.

## 3. Discrepanza schema/catalogo

Il database verificato è `gestionale-auto-prod`. Nel codice 23 entità dichiarano `@Table(schema = "gestionale_auto")`; quattro entità operative non dichiarano schema e dipendono dal database/catalogo selezionato dalla connessione.

La configurazione corrente:
- usa `spring.datasource.url=${DATABASE_URL}`;
- usa il driver `com.mysql.cj.jdbc.Driver`;
- dichiara `org.hibernate.dialect.MySQLDialect`;
- non dichiara `hibernate.default_schema` né `hibernate.default_catalog`.

**Conclusione:** la discrepanza testuale è reale, ma l'effetto SQL non può essere dedotto dal solo valore di `@Table(schema=...)`. MySQL/TiDB usa il database come namespace e Hibernate/MySQLDialect può trattare la qualificazione in modo diverso da un database con schemi separati. Occorre acquisire, senza cambiare configurazione, il JDBC URL effettivo senza credenziali, `Connection.getCatalog()`, `Connection.getSchema()`, i metadati JDBC e l'SQL generato da Hibernate per una lettura rappresentativa. Verificare anche il nome catalogo restituito da `SELECT DATABASE()` sulla connessione applicativa.

**Non** rinominare database, tabelle o annotazioni in blocco prima di questa prova. Dopo la verifica si sceglierà un'unica convenzione coerente e si applicherà in modo controllato.

## 4. Errore runtime `tva1_0.dati`

La ricerca statica su `main` non ha trovato:
- `@Column(name = "dati")`;
- una proprietà persistente autonoma denominata `dati`;
- una query JPQL/native esplicita che selezioni `dati`.

Le proprietà persistenti individuate hanno nomi distinti e coerenti con il DDL:
- `DocumentoAmministrativo.datiEstratti` → `admin_documenti.dati_estratti`;
- `RigaRegistrazioneIva.datiOriginali` → `iva_registrazioni_righe.dati_originali`;
- `EventoRegistrazioneIva.datiPrecedenti/datiSuccessivi` → `dati_precedenti/dati_successivi`;
- `LiquidazionePeriodicaIva.datiSnapshot` e `LiquidazioneMargineGlobale.datiSnapshot` → `dati_snapshot`.

Non è quindi giustificato aggiungere una colonna generica `dati`. L'alias `tva1_0` da solo non identifica con certezza l'entità: gli alias Hibernate sono generati e possono variare.

**Evidenza necessaria per chiudere il caso:** stack trace completo con SQL Hibernate, versione/build effettivamente distribuita, endpoint/operazione che lo genera e query SQL completa. Confrontare il commit distribuito con `main`; verificare eventuali query native, proiezioni, `@Formula`, `@SecondaryTable`, vecchi artefatti o mapping presenti nella versione in esecuzione. Non introdurre una colonna workaround.

## 5. Disallineamenti tra DDL e mapping JPA

### 5.1 `auto`

- Il mapping usa `Auto.potenzaKw` e `Auto.cilindrataCc`. Con la physical naming strategy Spring/Hibernate standard i nomi Java camelCase sono convertiti rispettivamente in `potenza_kw` e `cilindrata_cc`, che sono le colonne presenti nel DDL.
- Le colonne legacy `potenzakW` e `cilindrataCc` del database non sono mappate dall'entità.
- La presenza delle colonne legacy non prova che siano vuote o eliminabili. Prima di ogni migrazione confrontare valori, null, divergenze e uso storico.

### 5.2 `auto_vetrina`

- Il DDL contiene `pubblicata_fb`; l'entità `AutoVetrina` non dichiara una proprietà persistente corrispondente.
- Il codice corrente non la espone attraverso il mapping JPA esaminato. Verificare se è una funzione legacy, se esistono endpoint/integrazioni che la usano e se va mantenuta.
- Non rimuovere la colonna senza una ricerca completa nel frontend, storico Git e processi di pubblicazione.

### 5.3 `movimenti_veicolo`

L'entità `Movimento` mappa solo il sottoinsieme operativo usato dai servizi economici. Il DDL contiene anche:
- `iva`;
- `fattura_id`;
- `created_at`.

Queste tre colonne non sono mappate dall'entità. Il servizio usa `veicolo_id`, `veicolo_targa`, `tipo`, `categoria`, `descrizione`, `data_movimento` e `importo`.

Inoltre:
- `id` è `BIGINT UNSIGNED` nel DDL, mentre Java usa `Long`; gli ID attuali sono piccoli, ma il dominio unsigned ha un intervallo superiore a quello di Java signed Long;
- `veicolo_id` è un semplice `Long`, non una relazione JPA verso `Auto`;
- non è presente una FK su `veicolo_id` né su `fattura_id`.

Non convertire automaticamente `Movimento` in una relazione JPA: i movimenti sono anche dati gestionali storici e occorre definire prima la politica di cancellazione e conservazione.

### 5.4 `importazioni_documentali`

`ImportazioneDocumentale.documentoId` è un campo scalare `Long`, non una relazione JPA. Il DDL non contiene FK su `documento_id`. I controlli dell'inventario hanno trovato zero importazioni con stato `REGISTRATA` prive di documento, ma il controllo non sostituisce una verifica di tutti gli stati e di tutti i valori non null.

### 5.5 `transazioni_permuta`

- I campi ID e le tre relazioni sono mappati, ma le associazioni verso auto e movimento sono dichiarate `@ManyToOne`; i vincoli UNIQUE su `auto_venduta_id` e `auto_ricevuta_id` esprimono cardinalità più restrittive. Valutare l'allineamento semantico, senza cambiare mapping durante questo audit.
- Il DDL imposta `ON DELETE CASCADE` sulle due auto e sul movimento di vendita: la cancellazione di un record correlato può eliminare la permuta.
- `TransazionePermutaService.deleteTransazione` cancella esplicitamente il movimento di vendita e poi elimina l'auto ricevuta; la FK cascade elimina la riga di permuta. **Il commento del servizio afferma anche che verrebbero eliminati i movimenti dell'auto ricevuta, ma il DDL non prevede alcuna FK da `movimenti_veicolo.veicolo_id` ad `auto.id`: il movimento di costo/acquisto dell'auto ricevuta non viene quindi eliminato dalla cascata e può restare orfano.**

Per un gestionale con storico commerciale e contabile, questa politica è ad alto rischio: prima di cambiarla definire annullamento/rettifica, conservazione documentale e trattamento dei movimenti. Non eliminare le cascata o cambiare il servizio in questo intervento documentale.

### 5.6 `fatture` e `v_permute_complete`

- `fatture` non ha un'entità JPA trovata su `main`; il flusso amministrativo attuale usa `admin_documenti` e `importazioni_documentali`. Prima di archiviare la tabella legacy, cercare riferimenti in tutti i servizi, script, dati e versioni precedenti.
- `v_permute_complete` è una vista SQL con DEFINER `avnadmin` e riferimenti qualificati al database. Il repository usa query native con join dirette e non dipende dalla vista per le letture principali. Verificare il DEFINER e il comportamento in caso di migrazione/restore; non ricreare o eliminare la vista senza valutare permessi e dipendenze.

## 6. Anomalie di integrità e probabile origine

### 6.1 Cinque movimenti senza auto

L'inventario rileva cinque righe in `movimenti_veicolo` il cui `veicolo_id` non trova corrispondenza in `auto`.

È stata individuata una possibile origine applicativa concreta:
- `AutoService.deleteAuto` verifica solo l'esistenza dell'auto;
- elimina le immagini della vetrina;
- esegue `autoRepository.deleteById(id)`;
- non verifica né elimina/trasferisce i movimenti collegati;
- il database non ha una FK da `movimenti_veicolo.veicolo_id` ad `auto.id`.

Questa combinazione può generare movimenti orfani. C'è anche un secondo percorso concreto: `TransazionePermutaService.deleteTransazione` elimina l'auto ricevuta confidando, secondo il commento, in una cascata sui suoi movimenti; il DDL però non collega i movimenti alle auto, quindi il movimento di acquisto creato per l'auto ricevuta può sopravvivere alla cancellazione e diventare orfano. Entrambi i percorsi sono cause plausibili e supportate dal codice/DDL, ma non dimostrano che tutti e cinque i record derivino da questi endpoint: per provarlo servono gli ID e lo storico applicativo/audit.

La cancellazione dell'auto può inoltre attivare le FK cascade di `transazioni_permuta`, eliminando la riga di permuta, mentre i movimenti non protetti da FK possono restare. Sono presenti anche FK restrittive da altre tabelle IVA verso `auto`, quindi l'esito dipende dai collegamenti esistenti.

**Azione raccomandata:** prima eseguire una query read-only che restituisca per ciascuno dei cinque record solo ID movimento, `veicolo_id`, targa snapshot, data, tipo, importo e categoria; cercare gli eventi applicativi disponibili. Non cancellare, ricreare o riassegnare record. Successivamente introdurre una politica esplicita di dismissione/annullamento del veicolo e impedire la cancellazione fisica quando esistono movimenti o documenti storici.

### 6.2 FK mancanti

| Relazione | Stato attuale | Valutazione |
|---|---|---|
| `importazioni_documentali.documento_id → admin_documenti.id` | FK assente | Candidata a FK dopo controllo di tutti i riferimenti non null |
| `movimenti_veicolo.veicolo_id → auto.id` | FK assente | Non aggiungere finché i cinque orfani non sono risolti e la politica di conservazione non è definita |
| `movimenti_veicolo.fattura_id → fatture.id` | FK assente | Verificare prima se il collegamento legacy è effettivamente usato e se tutti i riferimenti sono validi |

### 6.3 Indici ridondanti

- `users.username`: UNIQUE `username` e indice non univoco `idx_users_username` sulla stessa colonna.
- `users.email`: UNIQUE `email` e indice non univoco `idx_users_email` sulla stessa colonna.
- `movimenti_veicolo.id`: indice UNIQUE `id` oltre alla PRIMARY KEY.

Non risultano due indici UNIQUE per username/email: il doppione è tra indice UNIQUE e indice ordinario. La rimozione dell'indice ordinario è una possibile ottimizzazione, subordinata a verifica del piano query e della capacità di Hibernate di ricreare gli indici con `ddl-auto=update`.

## 7. Configurazione e rischio migrazioni

La configurazione `application.properties` su `main` contiene `spring.jpa.hibernate.ddl-auto=update`. Il `pom.xml` non dichiara Flyway o Liquibase; la dipendenza database è MySQL Connector/J e i test includono H2.

Il workflow `.github/workflows/backend-ci.yml` esegue `mvn test` su Java 17 per push e pull request verso `main`. Non è presente in questo workflow un test d'integrazione contro TiDB/MySQL.

**Rischio:** `ddl-auto=update` può introdurre modifiche automatiche al DDL all'avvio, mentre i test H2 non garantiscono compatibilità con TiDB, enum MySQL, unsigned, collations, indici, viste e vincoli reali.

**Piano proposto, non eseguito:**
1. acquisire backup verificato e baseline DDL della produzione;
2. confrontare schema e mapping senza avviare Hibernate in modalità update;
3. predisporre migrazioni SQL versionate e idempotenza/ordine verificati;
4. applicare le migrazioni su copia isolata del database e testare rollback;
5. aggiungere test d'integrazione MySQL-compatible/TiDB per i mapping critici;
6. passare a `ddl-auto=validate` solo quando tutte le entità validate corrispondono allo schema;
7. pianificare deploy con backup, finestra, monitoraggio e rollback.

Non modificare la configurazione di produzione prima di avere completato i punti precedenti.

## 8. Altri controlli funzionali rilevanti

- La configurazione IVA ha valori `DA_CONFERMARE` / `DA_VERIFICARE` nel database. Il codice imposta anche default prudenziali, ma la UI e i servizi devono sempre usare lo stato persistito e bloccare liquidazioni definitive non confermate.
- `Movimento` alimenta `EconomiaService` e i report del parco auto: non è prima nota e non deve essere trasformato in scrittura contabile automatica.
- `PrimaNota` usa `CascadeType.ALL` e `orphanRemoval=true` sulle righe. È adatto alla gestione dell'aggregato in bozza, ma i servizi devono impedire modifiche/cancellazioni distruttive dopo contabilizzazione.
- La tabella `users` contiene un solo ruolo effettivo `ROLE_USER` nel codice `User.getAuthorities()`; l'autorizzazione è ancora poco granulare rispetto a un gestionale multi-ruolo.

## 9. Incongruenze interne all'inventario da ricontrollare

Nel riepilogo delle colonne della Query 2 fornito insieme all'inventario, `prima_nota` non riportava `utente_creazione`, mentre il DDL `SHOW CREATE TABLE prima_nota` e l'entità JPA lo includono come `NOT NULL`. Il dato va ricontrollato sull'output grezzo della Query 2; il DDL e il mapping concordano tra loro.

## 10. Piano di intervento ordinato

| Priorità | Attività | Modifiche consentite in questa fase |
|---|---|---|
| P0 | Raccogliere SQL completo e build distribuita per `tva1_0.dati` | Solo log/diagnosi |
| P0 | Verificare catalog/schema dalla connessione applicativa e SQL generato | Solo letture e test isolati |
| P0 | Disabilitare il rischio di DDL automatico in produzione con un piano di migrazione | Nessuna modifica finché il piano non è validato |
| P1 | Identificare i cinque movimenti orfani | Query read-only |
| P1 | Correggere la politica di cancellazione di auto e permute | Proposta e test su copia; no cancellazioni reali |
| P1 | Verificare colonne duplicate e colonne non mappate | Query read-only e ricerca codice |
| P2 | Valutare FK mancanti e indici ridondanti | Migrazioni solo dopo backup, test e approvazione |
| P2 | Test d'integrazione TiDB/MySQL e validazione JPA | Ambiente isolato |

## 11. Regole di sicurezza

Questo audit non autorizza:
- modifiche manuali al database di produzione;
- eliminazione o aggiornamento dei cinque movimenti orfani;
- eliminazione di colonne o indici;
- aggiunta/rimozione di FK o cascade;
- modifica in blocco delle annotazioni `schema`;
- sostituzione di `ddl-auto` in produzione senza test e piano;
- cancellazione o riscrittura di dati contabili/fiscali.

Ogni intervento strutturale richiede verifica del codice, analisi dei dati esistenti, backup, piano di rollback e approvazione esplicita del proprietario del progetto.

## 12. Esito

L'inventario mostra una base relazionale già articolata e in larga parte corrispondente alle entità JPA. Le anomalie più urgenti non sono una semplice necessità di rinominare colonne: sono la configurazione `ddl-auto=update`, la verifica effettiva del catalogo, l'errore runtime non ancora ricondotto a una query, e le cancellazioni fisiche che possono compromettere lo storico operativo.

**Nessuna modifica applicativa o al database è stata eseguita nell'ambito di questo audit.**
