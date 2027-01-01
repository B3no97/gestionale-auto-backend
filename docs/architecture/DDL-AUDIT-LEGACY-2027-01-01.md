# Inventario DDL legacy — PR #161 tranche B4

## Metodo e limiti

Inventario statico delle annotazioni JPA presenti sul branch, non introspezione del database. Non sono state eseguite query TiDB, migration, reset, deploy o prove su dati reali. Il catalogo JDBC di riferimento del progetto è quello selezionato dalla connessione; non va introdotto un catalogo hardcoded.

## Entità con `@Table(schema = "gestionale_auto")`

Le 23 entità individuate nel branch:

| Entità | Tabella |
|---|---|
| `User` | `users` |
| `Auto` | `auto` |
| `MovimentoF24` | `iva_movimenti_f24` |
| `RegistrazioneIva` | `iva_registrazioni` |
| `PrimaNota` | `prima_nota` |
| `RigaPrimaNota` | `prima_nota_righe` |
| `ContoContabile` | `conti_contabili` |
| `PeriodoContabile` | `periodi_contabili` |
| `CausaleContabile` | `causali_contabili` |
| `EventoRegistrazioneIva` | `iva_registrazioni_eventi` |
| `RegolaClassificazioneIva` | `iva_regole_classificazione` |
| `LiquidazionePeriodicaIva` | `iva_liquidazioni_periodiche` |
| `EventoOperazioneMargineIva` | `iva_operazioni_margine_eventi` |
| `LiquidazioneMargineGlobale` | `iva_liquidazioni_margine_globale` |
| `RigaCausaleContabile` | `causali_contabili_righe` |
| `EventoPeriodoContabile` | `periodi_contabili_eventi` |
| `AllegatoAmministrativo` | `admin_documenti_allegati` |
| `DocumentoAmministrativo` | `admin_documenti` |
| `ImportazioneDocumentale` | `importazioni_documentali` |
| `AnagraficaAmministrativa` | `admin_anagrafiche` |
| `ConfigurazioneIva` | `iva_configurazioni` |
| `OperazioneMargineIva` | `iva_operazioni_margine` |
| `RigaRegistrazioneIva` | `iva_registrazioni_righe` |

`RegimeIvaVeicolo` non dichiara più il parametro schema nel branch corrente. Il reset fisico è separato e già usa `Connection.getCatalog()`; la stringa di schema eventualmente presente nel servizio reset non è un mapping JPA.

## Cosa può fare Hibernate `ddl-auto=update`

Il runner `ApprovedSchemaMigration` applica soltanto il DDL allowlistato di Tranche A sul catalogo JDBC corrente. Questo non disabilita Hibernate DDL.

Con `ddl-auto=update`, Hibernate può autonomamente:
- tentare di creare tabelle entity mancanti;
- aggiungere colonne mappate mancanti;
- creare indici e vincoli derivati da `@Table`, `@Column`, `@JoinColumn`, `@Index`, `@UniqueConstraint`;
- tentare di creare/risolvere foreign key tra entità;
- operare su un namespace qualificato dalle annotazioni `schema="gestionale_auto"`, distinto dal catalogo JDBC corrente su MySQL/TiDB.

Queste operazioni possono coinvolgere le 23 tabelle sopra, oltre alle entità senza schema esplicito, e non sono governate dalla allowlist del runner. L'assenza di un'annotazione schema non implica assenza di DDL: conta anche la mappatura completa delle entità.

## Rischio deploy preciso

Il branch contiene ancora 23 mapping legacy che qualificano il namespace `gestionale_auto`. Il catalogo atteso dalla connessione è quello corrente del progetto (non va codificato nel sorgente). Senza introspezione read-only del catalogo reale non è possibile certificare che tutte le 23 tabelle siano risolvibili tramite il namespace qualificato.

In avvio, Hibernate può quindi:
1. fallire il bootstrap perché il namespace qualificato non esiste o non è accessibile;
2. tentare DDL in un namespace differente da quello selezionato dalla connessione;
3. non vedere correttamente tabelle/constraint preesistenti e tentare creazioni o aggiornamenti non previsti.

`LiquidazionePeriodicaIva` è particolarmente rilevante: le entità B3 rettifica/differimento/F24 hanno relazioni JPA verso di essa. Il mapping legacy esplicito può influire sulla risoluzione delle FK e sulle query delle nuove funzioni.

## Perché non sono state rimosse le annotazioni in B4

Rimuovere `schema` da tutte le 23 entità senza verificare il catalogo reale e senza una matrice completa di test di bootstrap/DDL potrebbe cambiare il target delle query e delle FK. Non è stato quindi considerato sicuro modificare in massa i mapping legacy in una tranche che non può accedere a TiDB. Le nuove entity B1–B4 non introducono nuove annotazioni `schema="gestionale_auto"` né nuove query native con tale prefisso.

## Mitigazione obbligatoria prima del deploy

1. Eseguire un inventario read-only di `SELECT DATABASE()`, tabelle, colonne, indici e FK nel catalogo corrente, senza esportare dati applicativi.
2. Confrontare il risultato con i mapping delle 23 entità e con il DDL allowlistato Tranche A.
3. In ambiente isolato con copia strutturale, provare bootstrap e validazione JPA dopo rimozione controllata dei qualificatori non compatibili; includere test di relazioni/lock di `LiquidazionePeriodicaIva`.
4. Solo dopo tale prova, pianificare una modifica separata e revisionata per rimuovere i qualificatori sicuri. Non sostituirli con un catalogo hardcoded.
5. Non procedere al deploy se Hibernate tenta DDL non allowlistato o se il namespace non è coerente.

Rollback: ripristinare il commit precedente dei mapping se la modifica è soltanto sorgente; non eseguire rollback DDL automatico. Le modifiche DDL applicate da Hibernate o dal runner richiedono piano separato e backup verificato.
