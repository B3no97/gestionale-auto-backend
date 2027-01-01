# Inventario DDL legacy — Fase C catalogo/DDL

**Riferimento:** branch `release/allineamento-schema-core-2027-01-01`, PR #161.  
**Metodo:** lettura statica di tutte le classi JPA del branch e del DDL storico già disponibile. Nessun accesso TiDB/Render/Vercel e nessuna query su dati reali.

## Esito del censimento

L'audit storico del 26/12/2026 riportava 23 entità con `@Table(schema="gestionale_auto")`. Alla partenza della Fase C (HEAD `851ae7126e159a84a2eb57f0f34b29d6099072d7`) il sorgente ne conteneva **22**: `RegimeIvaVeicolo` e `RegistrazioneIva` erano già senza qualificatore; nel frattempo era stata introdotta `RegolaClassificazioneIva` con qualificatore. La precedente documentazione B4 aveva mantenuto il conteggio storico 23 senza riallinearlo al sorgente. Le 22 annotazioni effettivamente presenti al HEAD di partenza sono state rimosse. La tabella continua a essere quella indicata da `@Table(name=...)`; cambia soltanto la risoluzione del namespace, ora demandata al catalogo JDBC corrente.

Le entità `RegimeIvaVeicolo` e `RegistrazioneIva` erano già senza schema esplicito e restano tali. Le altre entità non qualificate (vetrina, movimenti, permute ed esempi IVA) non sono state modificate.

## Inventario delle 22 entità corrette

Le colonne seguenti sono i nomi fisici risultanti dalle annotazioni JPA e dalla physical naming strategy Spring/Hibernate (camelCase → snake_case dove non è specificato `@Column(name=...)`). Le FK elencate sono le associazioni JPA esplicite; i campi scalari `Long` non sono FK JPA.

| Entità | Tabella | Colonne mappate | FK JPA |
|---|---|---|---|
| `User` | `users` | id, username, email, password, nome_completo, enabled, account_non_expired, account_non_locked, credentials_non_expired, created_at, updated_at, last_login_at | — |
| `Auto` | `auto` | id, marca, modello, targa, numero_telaio, data_acquisto, anno_immatricolazione, data_scadenza_revisione, chilometraggio, potenza_kw, cilindrata_cc, carburante, cambio, colore, stato | — |
| `AnagraficaAmministrativa` | `admin_anagrafiche` | id, denominazione, ruolo, partita_iva, codice_fiscale, indirizzo, comune, cap, provincia, email, telefono, pec, codice_sdi, note, creato_il, modificato_il | — |
| `DocumentoAmministrativo` | `admin_documenti` | id, tipo, stato, numero_documento, data_documento, data_scadenza, anagrafica_id, imponibile, imposta, totale, valuta, descrizione, dati_estratti, creato_il, modificato_il | anagrafica_id → admin_anagrafiche.id |
| `AllegatoAmministrativo` | `admin_documenti_allegati` | id, documento_id, nome_originale, percorso_storage, tipo_contenuto, dimensione_bytes, sha256, caricato_il | documento_id → admin_documenti.id |
| `ImportazioneDocumentale` | `importazioni_documentali` | id, nome_originale, tipo_contenuto, dimensione_bytes, sha256, percorso_storage, stato, anteprima_json, errore, documento_id, creato_il, modificato_il | documento_id è scalare; nessuna FK JPA |
| `ContoContabile` | `conti_contabili` | id, codice, descrizione, classe, tipo_partitario, movimentabile, attivo, creato_il, modificato_il, conto_padre_id | conto_padre_id → conti_contabili.id |
| `CausaleContabile` | `causali_contabili` | id, codice, descrizione, tipo_documento, attiva, autocontabilizza, versione, anagrafica_id, creata_il, modificata_il | anagrafica_id → admin_anagrafiche.id |
| `RigaCausaleContabile` | `causali_contabili_righe` | id, causale_id, numero_riga, fonte_importo, verso, descrizione, conto_id, associa_anagrafica_documento | causale_id → causali_contabili.id; conto_id → conti_contabili.id |
| `PrimaNota` | `prima_nota` | id, data_registrazione, descrizione, origine, riferimento_origine, chiave_idempotenza, storno, motivo_storno, motivo_annullamento, utente_annullamento, annullata_il, stato, utente_creazione, utente_contabilizzazione, contabilizzata_il, documento_id, storno_di_id, creato_il, modificato_il | documento_id → admin_documenti.id; storno_di_id → prima_nota.id |
| `RigaPrimaNota` | `prima_nota_righe` | id, prima_nota_id, conto_id, anagrafica_id, conto_codice_snapshot, conto_descrizione_snapshot, numero_riga, descrizione, dare, avere | prima_nota_id → prima_nota.id; conto_id → conti_contabili.id; anagrafica_id → admin_anagrafiche.id |
| `PeriodoContabile` | `periodi_contabili` | id, anno, data_inizio, data_fine, stato, chiuso_il, chiuso_da, creato_il, modificato_il | — |
| `EventoPeriodoContabile` | `periodi_contabili_eventi` | id, periodo_id, tipo, utente, motivo, creato_il | periodo_id → periodi_contabili.id |
| `ConfigurazioneIva` | `iva_configurazioni` | id, partita_iva, regime_fiscale, metodo_margine, periodicita, regime_versamento_trimestrale, stato, valida_dal, note, creato_il, modificato_il | — |
| `OperazioneMargineIva` | `iva_operazioni_margine` | id, tipo, data_operazione, anno_protocollo, numero_protocollo, importo_lordo, aliquota_iva, riferimento_riga, note, stato, metodo_margine_snapshot, riferimento_normativo, creata_da, validata_da, validata_il, auto_id, documento_id, creata_il, modificata_il | auto_id → auto.id; documento_id → admin_documenti.id |
| `EventoOperazioneMargineIva` | `iva_operazioni_margine_eventi` | id, operazione_id, tipo, utente, motivo, creato_il | operazione_id → iva_operazioni_margine.id |
| `RigaRegistrazioneIva` | `iva_registrazioni_righe` | id, registrazione_id, numero_riga, aliquota_iva, natura, imponibile, imposta, esigibilita_iva, trattamento, percentuale_detraibilita, riferimento_normativo, dati_originali | registrazione_id → iva_registrazioni.id |
| `EventoRegistrazioneIva` | `iva_registrazioni_eventi` | id, registrazione_id, tipo, utente, motivo, dati_precedenti, dati_successivi, creato_il | registrazione_id → iva_registrazioni.id |
| `LiquidazionePeriodicaIva` | `iva_liquidazioni_periodiche` | id, dal, al, periodicita, stato, credito_precedente, saldo, importo_da_versare, credito_da_riportare, dati_snapshot, creata_da, confermata_da, confermata_il, annullata_da, annullata_il, motivo_annullamento, creata_il, modificata_il | — |
| `LiquidazioneMargineGlobale` | `iva_liquidazioni_margine_globale` | id, dal, al, periodicita, stato, riporto_negativo_iniziale, margine_del_periodo, margine_dopo_riporto, margine_positivo_lordo, eccedenza_negativa_da_riportare, dati_snapshot, creata_da, confermata_da, confermata_il, annullata_da, annullata_il, motivo_annullamento, creata_il, modificata_il | — |
| `MovimentoF24` | `iva_movimenti_f24` | id, liquidazione_id, data_pagamento, protocollo, codice_tributo, anno_riferimento, importo_debito, importo_credito, stato, note, creato_da, validato_da, validato_il, annullato_da, annullato_il, motivo_annullamento, creato_il | liquidazione_id → iva_liquidazioni_periodiche.id |
| `RegolaClassificazioneIva` | `iva_regole_classificazione` | id, codice_regola, versione, nome, stato, valida_dal, valida_al, piva_fornitore, direzione, tipo_documento, natura, aliquota, descrizione_contiene, veicolo_id, trattamento, classificazione, percentuale_detraibilita, priorita, approvata_da, approvata_il, creata_da, creata_il, modificata_il, audit_json | veicolo_id è scalare; nessuna FK JPA |

## Evidenza di appartenenza al catalogo corrente

- **21 delle 22 tabelle** della matrice risultano già nel perimetro dell'inventario storico del 26/12/2026, che documenta 28 tabelle base e una vista nel database `gestionale-auto-prod`. Le due entità storiche `RegimeIvaVeicolo` e `RegistrazioneIva` sono già prive di schema esplicito al HEAD di partenza; la tabella `iva_regole_classificazione` sostituisce una di quelle due nella matrice delle 22 annotazioni correnti.
- **`iva_regole_classificazione`** è elencata come tabella preservata nel documento `docs/reset-fisico-documenti-2026-12-29.md`. Il servizio `ResetFisicoDocumentiService.conteggi()` la interroga tramite `tabellaEsiste()` e `q()`; per MySQL/TiDB queste funzioni usano `Connection.getCatalog()`, non il literal `gestionale_auto`. È quindi evidenza statica aggiuntiva che la tabella è trattata nel catalogo JDBC corrente.
- Le query native di `TransazionePermutaRepository` operano senza qualificatore e il reset fisico enumera il catalogo corrente. Non sono state introdotte nuove query con database/schema hardcoded.

Queste evidenze sono documentali e statiche. Non sono una nuova lettura live di TiDB: l'ultimo controllo read-only sul catalogo reale non è stato ripetuto in Fase C per rispettare il vincolo di non accesso.

## Risoluzione catalogo e configurazioni

| Ambiente | Configurazione rilevata | Risoluzione |
|---|---|---|
| Produzione | `application.properties`: `spring.datasource.url=${DATABASE_URL}`, driver MySQL, MySQLDialect; nessun `hibernate.default_schema` / `default_catalog` | Catalogo scelto dal JDBC URL/connessione. Nessun nome DB codificato nel mapping |
| Sviluppo locale | `application-dev.properties`: URL MySQL locale `gestionale_auto_dev`; nessun default schema Hibernate | Catalogo scelto dall'URL locale |
| Staging H2 separato | Nessun `application-staging.properties` trovato | Nessun profilo staging di prodotto da modificare o introdurre |
| Test H2 | URL H2 con creazione sintetica schema; ora `src/test/resources/application.properties` imposta `hibernate.default_schema=gestionale_auto` | Schema H2 di test scelto dalla configurazione test, non dalle entità |

## Query native e reset fisico

È presente un repository con query native di produzione: `TransazionePermutaRepository`. Le query `findAllComplete`, `findCompleteById`, `findCompleteByAutoVendutaId` e `findCompleteByAutoRicevutaId` leggono `transazioni_permuta` e fanno JOIN su `auto` senza prefisso schema/catalogo; non richiedono modifica. Gli altri repository usano JPQL/metodi derivati o query non qualificate. Non risultano query native di produzione con prefisso `gestionale_auto.`. La stringa qualificata trovata in `ResetFisicoDocumentiServiceTest` è test-only.

`ResetFisicoDocumentiService` resta invariato. La costante `SCHEMA="gestionale_auto"` è usata come fallback per metadata e qualificazione H2; per MySQL/TiDB il servizio usa `Connection.getCatalog()` tramite `catalogoCorrente()` e qualifica la tabella con il catalogo effettivo. Il reset fisico, i blocker FK, la preview, il backup firmato, l'autorizzazione admin e le conferme non sono stati modificati.

## DDL automatico e readiness

`spring.jpa.hibernate.ddl-auto` ora ha default `none`; l'override esistente `SPRING_JPA_HIBERNATE_DDL_AUTO` continua a consentire `none` o `validate`. Non sono state aggiunte variabili e non sono state lette/modificate variabili Render. Un override già presente nell'ambiente può ancora prevalere: il valore effettivo di produzione resta da verificare in sede di deploy.

`validate` non è certificato. Il solo inventario DDL storico disponibile documenta questi disallineamenti:
- `auto`: il mapping usa `potenza_kw` e `cilindrata_cc`; il DDL storico riporta anche le colonne legacy `potenzakW` e `cilindrataCc`, non mappate. Le due colonne snake_case risultavano presenti.
- `auto_vetrina`: `pubblicata_fb` è presente nel DDL storico ma non è mappata da JPA.
- `movimenti_veicolo`: `iva`, `fattura_id` e `created_at` sono presenti nel DDL storico ma non mappate; `id` è BIGINT UNSIGNED mentre Java usa Long; `veicolo_id` non ha FK fisica.
- `importazioni_documentali.documento_id` è scalare e il DDL storico non aveva FK verso `admin_documenti.id`.
- Il mapping JPA non descrive ogni colonna legacy non mappata; colonne extra non sono necessariamente un errore di validate. Mancano comunque metadati strutturali aggiornati per certificare tutti i tipi, indici, unique e FK delle tabelle preesistenti.

Non si aggiungono FK ai movimenti, non si eliminano colonne/indici legacy e non si cambia la semantica delle relazioni. La modalità `none` evita DDL Hibernate; `validate` potrà essere abilitata soltanto dopo confronto completo con un dump strutturale read-only aggiornato.

## Bootstrap sintetico e idempotenza

- Test H2 con nomi database sintetici contenenti trattini.
- Schema H2 `gestionale_auto` selezionato dal runner/configurazione di test.
- `ApprovedSchemaMigration` implementa anche `HibernatePropertiesCustomizer`: Hibernate lo acquisisce durante la costruzione dell'EntityManagerFactory e l'InitializingBean completa il runner prima del bootstrap JPA.
- Metadata H2 filtrati per schema corrente; schema H2 assente → fail-closed, niente fallback silenzioso su PUBLIC.
- Test delle FK additive verso `iva_registrazioni_righe`, `iva_liquidazioni_periodiche`, `iva_riconciliazioni_annuali`, `importazioni_documentali` e `importazioni_zip_batch`.
- Seconda esecuzione del runner: 11 tabelle additive presenti, nessuna duplicazione.
- Test di contratto riflessivo fallisce se una qualsiasi entità JPA torna a dichiarare `@Table(schema=...)`.

Questi test sono sintetici H2: 538 test superati, 0 failure, 0 error, 0 skipped nel run push e nel run pull_request sullo stesso HEAD. Non equivalgono a un test TiDB/MySQL reale, che è escluso dai vincoli della Fase C.

## Residui e condizioni di deploy

1. Confermare in modo read-only il catalogo effettivo della connessione produzione e l'assenza di tabelle omonime in namespace diversi.
2. Ottenere un dump strutturale aggiornato (solo DDL/metadata) per certificare tutte le colonne, tipi, indici e FK; senza questo, `validate` resta non certificato.
3. Verificare che l'eventuale override Render preesistente di `SPRING_JPA_HIBERNATE_DDL_AUTO` sia `none` o `validate`; nessuna modifica variabili è stata eseguita.
4. Eseguire bootstrap/validate su copia strutturale MySQL/TiDB isolata, senza dati applicativi.
5. Solo dopo esito positivo, pianificare deploy separato e monitorato.

Rollback: revert dei commit sorgente; nessun DDL reale è stato eseguito. Non rimuovere tabelle additive Tranche A e non eseguire rollback DDL automatici.
