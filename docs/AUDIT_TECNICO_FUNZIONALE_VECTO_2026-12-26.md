# Audit tecnico e funzionale VECTO — 26 dicembre 2026

> Stato: audit statico dei repository completato; inventario del database reale in attesa di esecuzione read-only.  
> Ambito: backend `B3no97/gestionale-auto-backend`, frontend `B3no97/gestionale-auto-frontend`, branch `main` e frontend `staging`.  
> Nessun dato di produzione è stato letto o modificato durante questo audit.

## 1. Executive summary

VECTO possiede già fondamenta significative per documenti, prima nota, piano dei conti, causali, partitario, registrazioni IVA e calcolo del margine globale. Non è però ancora un ERP completo: mancano interi domini (tesoreria e ciclo commerciale), la gestione dei movimenti economici dei veicoli è ancora concentrata in un modello generico, e il database è gestito da Hibernate con `ddl-auto=update`.

**Non introdurre nuove entità o modifiche strutturali sul database di produzione prima di avere completato l'inventario dello schema e dei dati, e prima di predisporre migrazioni esplicite e reversibili.**

### Priorità immediate

1. Fotografare schema, vincoli, indici e volumi reali TiDB con le query read-only in `docs/sql/INVENTARIO_READ_ONLY_TIDB.sql`.
2. Mettere sotto controllo le modifiche schema: migrazioni versionate, backup verificato e piano di rollback; non eseguire DDL sperimentale in produzione.
3. Correggere le informazioni UI non coerenti con la configurazione effettiva del metodo IVA.
4. Definire il confine dei movimenti economici esistenti prima di migrare o riscrivere dati.
5. Definire una strategia di storage documentale portabile e senza dipendenza obbligatoria da provider esterni.

## 2. Snapshot repository e CI

### Backend

- Repository: `gestionale-auto-backend`.
- Branch verificato: `main`.
- Commit verificato: `022c9895f3acc52ca6222d6a0f8065506f244f9f`.
- Albero Git: 313 entry, non troncato.
- Stack dichiarato in `pom.xml`: Spring Boot 3.5.7, Java 17, Spring Data JPA, Spring Security, MySQL Connector/J, PDFBox; H2 è usato per test.
- Ultima GitHub Actions Backend CI sul commit main: run 83, esito `success`; workflow esegue `mvn test`.
- Non è stato eseguito un deploy Render in questo audit.

### Frontend

- Repository: `gestionale-auto-frontend`.
- `main`: commit `e59208d7afe8989ae108753483d3e572f8bfd4d0`.
- `staging`: commit `ed6a45954e125bc7a79cc5ba4e27317510525455`, 10 commit avanti rispetto a main, nessun commit indietro.
- Il branch `staging` contiene il workflow `.github/workflows/staging-pages.yml` e la configurazione `environment.pages.ts`.
- Deploy GitHub Pages del branch staging: run 8, esito `success`.
- La configurazione staging punta a `https://gestionale-auto-backend.onrender.com/api`, cioè al backend di produzione. Le prove con effetti persistenti non devono essere eseguite su questo ambiente.
- Il workflow CI del branch main esegue build Angular con Node 22. Il deploy Pages è un workflow separato presente su staging.

**Decisione:** non unire automaticamente i 10 commit del branch frontend staging a main. Prima vanno esaminati e separati i cambiamenti di ambiente e le modifiche funzionali; staging è al momento il canale di pubblicazione di test, ma usa servizi di produzione.

## 3. Mappa funzionale effettivamente presente

| Dominio | Stato nel codice | Osservazioni |
|---|---|---|
| Parco Auto | Presente | Entità `Auto`, inventario, dettaglio, stati essenziali, movimenti e permute. |
| Vetrina | Presente | Annunci, immagini, pubblicazione e ripubblicazione sito. |
| Documenti | Parziale ma già concreto | XML FatturaPA/PDF/ZIP, coda persistente, anteprima, allegati, hash e riconoscimento anagrafica. |
| Anagrafiche | Presente, modello semplice | Cliente/fornitore/entrambi/altro; non ancora un'anagrafica ERP completa con ruoli multipli e identificativi versionati. |
| Contabilità | Base significativa | Piano conti, causali, prima nota, righe Dare/Avere, bozze, contabilizzazione, storni, periodi, mastri, partitario e bilancio di verifica. |
| IVA | Base significativa | Configurazione, registrazioni IVA, eventi, operazioni margine, calcolo e chiusura del margine globale, liquidazioni periodiche e F24. |
| Vendite e acquisti | Non presente come dominio autonomo | Esistono stati auto e operazioni/permute, non un workflow commerciale completo con trattativa, contratto, caparra, consegna e fatturazione collegati. |
| Tesoreria | Non presente | Non risultano entità e servizi dedicati a conti finanziari, partite/scadenze, incassi, pagamenti, movimenti bancari e riconciliazione. |
| Controllo di gestione | Parziale e accorpato all'economia veicoli | Report e calcoli leggono `movimenti_veicolo`; manca un dominio separato per quaderno gestionale, budget, forecast e scenari. |
| Configurazione e sicurezza ruoli | Parziale | JWT e autenticazione presenti; l'utente restituisce `ROLE_USER`, non emerge un sistema completo di ruoli e permessi per dominio. |

## 4. Rilievi tecnici prioritari

### A01 — Schema DB gestito automaticamente in produzione — CRITICO

`application.properties` dichiara `spring.jpa.hibernate.ddl-auto=update`. Non risultano dipendenze Flyway/Liquibase né una directory di migrazioni SQL versionate nel backend.

Conseguenze:
- l'evoluzione dello schema non è esplicita né riproducibile come sequenza di migrazioni;
- una nuova entità o modifica JPA può indurre Hibernate a modificare lo schema al bootstrap;
- manca una revisione controllata delle modifiche DB e un piano di rollback.

Azione: inventario DB; introdurre migrazioni versionate; prima di disabilitare `update`, confrontare lo schema esistente con le entità e predisporre il baseline. Non cambiare subito la proprietà in produzione senza un piano verificato.

### A02 — Dominio gestionale e contabile ancora accorpati — CRITICO

`Movimento` mappa `movimenti_veicolo` con veicolo, targa, tipo costo/ricavo, categoria, descrizione, data e importo. `EconomiaService` usa questi movimenti per margine, capitale immobilizzato e report. Il metodo `vendi` può creare il costo d'acquisto mancante, spese e ricavo di vendita direttamente in questa tabella.

Questo è un registro economico operativo generico, non una contabilità ufficiale, non una partita e non un movimento finanziario. Il modello non distingue in modo strutturato stima, budget, consuntivo gestionale, importo documentato, costo contabilizzato, pagamento o ricavo fiscalmente rilevato.

Azione: non rinominare né cancellare `movimenti_veicolo`. Prima classificare ogni riga storica, conservarne provenienza e semantica, quindi introdurre il dominio gestionale separato e migrare in modo verificabile. Nessun importo deve propagarsi automaticamente verso contabilità/IVA o viceversa.

### A03 — Identità del veicolo incompleta — ALTA

`Auto` contiene targa univoca, marca/modello, data acquisto, stato Disponibile/Venduta e dati tecnici; non contiene VIN/telaio. Gli stati non descrivono fasi come in valutazione, prenotata, in preparazione, consegnata o archiviata.

Azione: introdurre VIN con normalizzazione e controlli di unicità dopo aver analizzato i record esistenti; progettare gli eventi di ciclo vita senza rompere le enum e le schermate correnti.

### A04 — Documenti: conservazione originale già presente, robustezza da completare — ALTA

Il percorso di conferma della coda crea un allegato definitivo `AllegatoAmministrativo` tramite `AmministrazioneService.aggiungiAllegato` prima di eliminare l'oggetto temporaneo. Il file originale viene quindi conservato nel percorso ordinario.

Rischi residui:
- storage esterno e transazione DB non sono atomici;
- se il commit DB fallisce dopo l'upload può rimanere un oggetto orfano;
- `StorageDocumentiService.elimina` intercetta e ignora gli errori di cancellazione;
- non è presente una procedura periodica di verifica tra record allegati e oggetti effettivi;
- `dati_estratti` è uno snapshot JSON nel record documento, non un archivio di estrazioni versionate con parser/versione/confidenza/campi verificati separati.

Azione: conservare l'attuale comportamento; introdurre riconciliazione storage/DB, verifica hash e versione estrazione. Non rimuovere o migrare gli allegati senza backup e controllo hash.

### A05 — Duplicati importazione: controllo non sufficiente sotto concorrenza — ALTA

La coda calcola SHA-256 e cerca un'importazione precedente, ma l'indice su `sha256` non è dichiarato univoco. Due richieste concorrenti dello stesso file possono superare entrambe il controllo applicativo prima del salvataggio.

Azione: progettare vincolo univoco e gestione conflitto, dopo aver individuato e risolto eventuali duplicati già presenti. Distinguere duplicato binario da duplicato semantico (stessa fattura con XML differente o riserializzato).

### A06 — Storage esterno non coerente con l'obiettivo di autonomia — ALTA

Il backend dipende da Supabase Storage per documenti e immagini; sono presenti `SupabaseConfig`, `StorageDocumentiService`, `SupabaseStorageService` e dipendenze client Supabase/OkHttp. È presente anche una configurazione opzionale di deploy hook per la vetrina.

L'obiettivo di VECTO è non dipendere da API o provider esterni. Non si può però eliminare Supabase improvvisamente: i record DB contengono percorsi che puntano agli oggetti esistenti.

Azione: introdurre un'interfaccia storage indipendente dal provider, inventariare gli oggetti, pianificare esportazione/verifica hash e migrazione verso storage controllato dall'azienda. Nessuna cancellazione del bucket prima della verifica completa.

### A07 — Mancanza di tesoreria e ciclo commerciale — ALTA

Non risultano package/controller dedicati a tesoreria, conti finanziari, movimenti bancari, partite, scadenze, incassi/pagamenti e riconciliazioni. Non esiste un workflow autonomo di trattative, contratti, caparre e consegne.

Azione: progettare prima i modelli e gli eventi di dominio; non simulare la tesoreria usando prima nota o movimenti veicolo.

### A08 — Configurazione IVA e testo UI non coerenti — ALTA

Nel backend `ConfigurazioneIva` è singleton (id=1), regime fiscale predefinito MARGINE, metodo margine `DA_VERIFICARE`, periodicità `DA_VERIFICARE` e stato `DA_CONFERMARE`. Nel frontend IVA è mostrato un avviso statico che afferma che M&C Auto ha indicato il metodo globale.

Questa frase non è coerente con la configurazione effettiva e con la decisione progettuale di non presumere il metodo. Il motore `MargineGlobaleService` calcola il metodo globale; non risulta un motore analitico equivalente nel modulo corrente. Sono inoltre esplicite avvertenze su casistiche non gestite.

Azione: correggere il testo UI per leggere il metodo effettivo dalla configurazione; mantenere i calcoli definitivi bloccati se metodo/stato non sono confermati; non dichiarare copertura completa del regime.

### A09 — Chiusura periodo contabile incompleta rispetto all'obiettivo ERP — MEDIA/ALTA

`PeriodiContabiliService.chiudi` controlla la presenza di bozze di prima nota e registra un evento di chiusura/riapertura. Non risulta una chiusura coordinata con riconciliazioni bancarie, partite, IVA, documenti mancanti, snapshot immutabile e quadrature di tutti i sottosistemi.

Azione: mantenere la funzione attuale, ma chiamarla chiusura del periodo contabile in senso applicativo limitato finché non vengono implementati i controlli di chiusura completa.

### A10 — Ruoli e autorizzazioni non ancora granulari — MEDIA/ALTA

L'entità utente restituisce `ROLE_USER`; Spring Security protegge gli endpoint autenticati e `@EnableMethodSecurity` è attivo, ma la ricerca nel repository ha trovato un uso puntuale di `@PreAuthorize`, non una matrice di autorizzazioni per i moduli.

Azione: definire ruoli/permessi prima di introdurre multiutente e accesso consulente. Non confondere autenticazione JWT con autorizzazione granulare.

### A11 — Test esistenti utili ma non equivalenti a test end-to-end su TiDB — MEDIA

Sono presenti test unitari per importazioni, contabilità, IVA, permute, inventario e vetrina; il workflow CI esegue test Maven con H2. Non è stata verificata la compatibilità dell'intero schema e delle query con il TiDB effettivo né sono stati eseguiti test end-to-end su un ambiente isolato.

Azione: aggiungere ambiente DB di test compatibile TiDB/MySQL e test di migrazione, concorrenza, idempotenza, storage e processi completi. Mai usare il DB di produzione come fixture.

## 5. Documenti e anagrafiche: stato e gap

### Già presente
- `admin_documenti`, `admin_documenti_allegati`, `admin_anagrafiche`, `importazioni_documentali`.
- XML FatturaPA e PDF, parsing, anteprima, ZIP con limiti, coda persistente, SHA-256.
- riconoscimento anagrafica e salvataggio allegato originale.
- proposta contabile automatica e tentativo di autocontabilizzazione governato da causali.

### Da completare
- righe documento tipizzate persistenti (non solo snapshot JSON);
- direzione documento e stato di verifica separati dal tipo e dallo stato amministrativo;
- estrazioni versionate e campi con provenienza/confidenza;
- collegamenti documentali canonici a veicolo, trattativa, partita, IVA e scritture;
- deduplica semantica, note di credito/debito e relazioni tra documenti;
- archivio e retention documentale verificabili;
- anagrafica con ruoli multipli e identificativi normalizzati.

## 6. Contabilità: cosa riutilizzare

Non riscrivere il modulo contabile. Riutilizzare e verificare:
- `ContoContabile`, gerarchia e tipo partitario;
- `CausaleContabile` e `RigaCausaleContabile`, versione e flag autocontabilizza;
- `PrimaNota` e `RigaPrimaNota`, Dare/Avere, origine, idempotenza, documento, storno;
- `PeriodoContabile` ed eventi;
- servizi di proposta, contabilizzazione, partitario, mastro e bilancio di verifica.

Gap prioritari: data competenza separata, numerazione e protocolli, scritture di apertura/chiusura, assestamenti, cespiti, rimanenze, audit append-only, riconciliazione con IVA e tesoreria, chiusura completa e report civilistici.

## 7. IVA: cosa riutilizzare e cosa non presumere

Riutilizzare le entità e i servizi esistenti per configurazione, registrazioni, eventi, regime veicolo, operazioni del margine, prospetti/chiusure, liquidazioni periodiche e F24.

Vincoli:
- configurazione singleton attuale: non è multi-azienda;
- metodo margine effettivo resta da confermare;
- motore globale non equivale a copertura di tutte le casistiche del margine;
- non imponibili/esportazioni e altre casistiche sono indicate come non gestite nel codice;
- la classificazione del veicolo deve rimanere verificata e documentata;
- la disciplina 2027 deve essere versionata per data di efficacia e validata professionalmente prima di adempimenti reali.

## 8. Database: inventario richiesto

L'audit statico non può dimostrare:
- quali tabelle sono effettivamente presenti nel database collegato a Render;
- numero reale di record, duplicati, null anomali e record orfani;
- DDL effettivo, indici e vincoli realmente applicati;
- stato di migrazioni pregresse o differenze tra entità JPA e DB;
- dimensione e contenuto degli oggetti in storage.

Per questo non vengono inventati conteggi né dichiarato un audit dei dati concluso. Il file SQL allegato legge solo metadati e genera query `COUNT(*)`/DDL da eseguire manualmente. Non contiene INSERT, UPDATE, DELETE, ALTER o DROP.

**Prima di eseguire la raccolta:** usare un utente DB con soli permessi SELECT su `gestionale_auto`, collegarsi al database corretto e non condividere password, URL con credenziali, token o dati personali. I risultati di conteggio e schema sono sufficienti; non servono righe fattura, nomi clienti o dati bancari.

## 9. Roadmap tecnica aggiornata

### Gate 0 — Inventario e protezione dati (bloccante)
1. Eseguire lo script read-only e restituire output schema/contatori.
2. Confrontare tabelle/colonne/vincoli con tutte le entità JPA.
3. Identificare duplicati e record orfani, senza correggerli automaticamente.
4. Verificare backup DB e storage e prova di ripristino.
5. Ricostruire il branch frontend staging e la differenza funzionale rispetto a main.
6. Definire una strategia di migrazioni versionate e ambiente di test.

### Gate 1 — Correzioni a basso rischio
1. Correggere avviso UI sul metodo margine.
2. Documentare la semantica corrente di `movimenti_veicolo`.
3. Migliorare i test del ciclo documento/allegato/storage e dei duplicati concorrenti.
4. Verificare l'accesso e i permessi di tutti gli endpoint amministrativi.

### Gate 2 — Fondazioni dati
1. Separazione dominio gestionale e contabilità.
2. Archivio documentale e estrazioni versionate.
3. Anagrafiche e collegamenti canonici.
4. Storage portabile con migrazione verificata.

### Gate 3 — Processi aziendali mancanti
1. Vendite/acquisti e pratiche.
2. Tesoreria, partite, scadenze e riconciliazione.
3. Contabilità completa e chiusure.
4. IVA completa e regole fiscali versionate.
5. Controllo di gestione, budget e forecast.

Non anticipare Gate 2/3 prima della conclusione del Gate 0.

## 10. Decisioni non modificabili senza dati o conferma

- Non cancellare o rinominare `movimenti_veicolo`.
- Non modificare direttamente schema o dati di produzione durante l'audit.
- Non presumere il metodo margine analitico/globale sulla base di testi UI o impostazioni predefinite.
- Non unire automaticamente staging frontend in main.
- Non eliminare Supabase finché tutti gli oggetti non sono stati esportati e verificati.
- Non utilizzare staging contro produzione per test di scrittura.
- Non considerare una prima nota o un prospetto IVA automaticamente idoneo a produrre adempimenti ufficiali.

## 11. Criterio di completamento dell'audit DB

L'audit DB sarà completato quando saranno disponibili:
- elenco tabelle e viste effettive;
- colonne, tipi, nullability e default;
- PK, FK, unique constraints e indici;
- conteggi esatti per tabella;
- elenco DDL delle tabelle;
- confronto con le entità JPA;
- report di duplicati/orfani solo su chiavi tecniche, senza esportare dati personali;
- verifica backup/ripristino e storage.

Fino ad allora lo stato corretto è: **audit repository completato; audit dei dati di produzione non ancora eseguibile senza output read-only del database**.
