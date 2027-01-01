# VECTO — fase 1 backend: matrice di porting selettivo (2027-01-01)

## Baseline verificata

- `main`: `8b8a9018956233eda330f39c1b0bf2d3bef36614`
- `staging-vm`: `07ad3def62900782b2695a54db4a2cc6af9e6f08`
- merge-base: `a8943cbcc03d1e9a801722ba8110bf18927d01b6`
- staging-vm ahead 654 / behind 92 rispetto a main; il confronto GitHub mostra 168 percorsi cambiati dal merge-base al branch staging.
- Branch di lavoro: `release/allineamento-vecto-2027-01-01`, creato da main.
- Nessun DDL eseguito e nessun dato/servizio reale contattato.

## Decisione di porting

Il confronto non autorizza un merge globale. Il branch staging contiene sia codice prodotto sia configurazione H2/seed/guard/workflow e migrazioni additive. In fase 1 non sono state copiate in blocco classi o configurazioni. Ogni tranche deve essere indipendente, con schema esistente, test di regressione e contratti già presenti su main.

### Matrice funzionale

| Funzione | Stato su main vs staging | Dipendenze / schema | Test staging rilevanti | Decisione fase 1 |
|---|---|---|---|---|
| Conferma singola fattura | Main ha già `ConfermaIvaSingolaService` e blocco massiva; staging ha evoluzioni ulteriori in revisione/registrazione | `iva_registrazioni`, `iva_registrazioni_righe`, snapshot documento; nessuna tabella nuova per il flusso base | `ConfermaIvaSingolaServiceTest`, `RevisioneIvaControllerSingleConfirmationTest`, `IvaCollaudoTestE2EIntegrationTest` | Già presente il flusso base; non sostituire la versione main. |
| Propagazione classificazione → registrazione | Staging arricchisce snapshot e controlli sorgente; main non è equivalente in tutti i casi | Staging aggiunge `data_ricezione` e `data_competenza_detrazione` a `iva_registrazioni`; alcuni metadati restano nel JSON. | `RegistrazioneIvaServiceTest`, `RevisioneIvaServiceTest` | Gate schema: non portare il servizio intero senza approvare le due colonne e verificare semantica. |
| Note credito/debito, segno e protocolli | Main già valida segni manuali; staging aggiunge riconoscimento TD04/TD08 e TD05/TD09, normalizzazione e controlli origine/riemissione | Una parte usa campi già esistenti (`tipo_documento_xml`, righe, protocollo); la parte di riemissione/allocazione dipende da ledger e revisioni | `RegistrazioneIvaServiceTest`, `ProtocolloIvaServiceTest` | Porting selettivo possibile solo dopo isolare il sottoinsieme senza nuove colonne/tabelle; non copiare il servizio completo. |
| Rettifiche liquidazione | Main non ha rettifiche append-only; staging introduce servizio e repository | Nuova `iva_liquidazioni_rettifiche`, FK a `iva_liquidazioni_periodiche`, unique (liquidazione_id, versione), indici periodo e liquidazione | `LiquidazionePeriodicaIvaServiceTest` | Richiede schema: bloccata. |
| Differimenti trimestrali | Main non ha ledger; staging gestisce differimento e recupero | Nuova `iva_differimenti_trimestrali`, FK a liquidazioni di origine/riscossione, unique liquidazione, indici anno/trimestre e stato/scadenza | `GestioneF24AnnualeServiceTest`, `ScadenzeF24Test` | Richiede schema: bloccata. |
| Proposte F24 trimestrali | Main ha movimenti F24 manuali; staging aggiunge proposta immutabile e scadenza | Nuova `iva_proposte_f24`; aggiunte `scadenza DATE NULL` e `acconto_6035_applicato DECIMAL(15,2) NOT NULL DEFAULT 0.00` | `MovimentoF24ServiceTest` | Richiede schema: bloccata. |
| F24 annuale / riconciliazione annuale | Assente su main; implementazione staging strutturata ma distinta dal semplice movimento F24 | Nuove `iva_riconciliazioni_annuali`, `iva_proposte_f24_annuali`; aggiunta `interessi_dichiarazione DECIMAL(15,2)` | `GestioneF24AnnualeServiceTest`, `GestioneF24AnnualeServiceH2IntegrationTest` | Richiede schema e approvazione funzionale/fiscale: bloccata. |
| Idempotenza operazioni IVA | Main usa vincoli/idempotenza locale dove già previsti; staging aggiunge store persistente trasversale | Nuova `iva_operazioni_idempotenti`, unique (ambito, chiave), indice creata_il | `IdempotenzaOperazioneIvaServiceTest` | Richiede schema: bloccata. |
| Allocazione acconti TD02/TD03 | Assente su main; staging ha controlli XML e ledger | Nuova `iva_riconciliazioni_acconti`, FK a righe registrazione, unique coppia righe e hash, indici veicolo/fattura finale | `RiconciliazioneAccontiIvaServiceTest` | Richiede schema: bloccata. |
| Prove pagamento acconti | Assente su main; staging registra evidenza e data pagamento | Nuova `iva_prove_pagamento_documento`, indice (documento_id, data_pagamento) | `ProvaPagamentoDocumentoServiceTest`, `ProvePagamentoSchemaH2Test` | Richiede schema/storage policy: bloccata. |
| ZIP batch riprendibile | Main ha pipeline ZIP esistente; staging introduce coordinatore persistente, lease e voci batch | Nuove `importazioni_zip_batch`, `importazioni_zip_batch_voci`, FK a importazioni_documentali, unique hash archivio e (batch_id, percorso_entry), indici stato | `ImportazioneZipBatchCoordinatorTest`, `ImportazioneZipBatchLeaseConcurrencyH2Test` | Richiede schema: bloccata. |
| ZIP orphan audit | Assente su main; staging produce report di candidati orfani | Nuova `importazioni_zip_orphan_scan` | `ImportazioneZipOrphanAuditServiceTest` | Richiede schema: bloccata; non è prerequisito IVA. |
| Parser ACI/PRA OCR | Assente su main; staging aggiunge parser deterministico, riconoscitore OCR e test sintetici | Il parser è puro; integrazione OCR richiede compatibilità con pipeline/importazione/storage e limiti runtime | `AciPraAttoParserTest`, `ImportazioneDocumentOcrImageTest` | Nessun DDL, ma non portato isolatamente: senza wiring non produce funzionalità e il test copre soprattutto parser sintetico. Valutare tranche separata. |
| Atti manuali | Main ha già il flusso UX/servizio pubblicato; staging presenta differenze residue | Dipende da `importazioni_documentali`, `admin_documenti`, `admin_allegati`, storage; verificare diff controller e service prima di sostituire | `CompilazioneManualeAttiServiceTest`, `AmministrazioneControllerUnifiedConfirmationTest` | Preservare main; nessuna sostituzione integrale. |
| Importazione documentale / OCR generale | Pipeline presente su entrambi, staging ha modifiche di timeout/heartbeat/estrazione | Stesse entità principali, ma modifiche a coda, storage e transazioni si intrecciano con main | `CodaImportazioniServiceTest`, `CodaImportazioniHeartbeatFaultTest`, `ImportazionePipelineH2IntegrationTest` | Non portare in blocco: richiede diff per metodo e test MySQL/TiDB oltre H2. |
| Gestione margine veicolo / prove | Staging rafforza evidenze e blocchi di classificazione | Nuove colonne in `iva_regimi_veicoli`: `identita_veicolo_verificata BOOLEAN NOT NULL DEFAULT FALSE`, `provenienza_verificata BOOLEAN NOT NULL DEFAULT FALSE`, `mancata_detraibilita_documentata BOOLEAN NOT NULL DEFAULT FALSE`, `tipologia_cedente VARCHAR(50)`, `riferimento_prova VARCHAR(500)`, `attestazione VARCHAR(1000)` | `GestioneIvaServiceTest`, `OperazioniMargineIvaServiceTest` | Richiede schema e prova documentale: bloccata. |
| Contabilità generale / causali / partite | Non inclusa nell'obiettivo di prodotto di questa fase | Dominio e schema ulteriori; PR #86 esclusa salvo dipendenza indispensabile dimostrata | Non applicabile | Esclusa. |

## Schema gate — elenco esatto da approvare prima del porting

Gli script seguenti sono stati letti dal branch staging; sono documentazione/migrazioni proposte e non prova di schema presente in produzione.

1. `gestionale_auto.iva_registrazioni`: aggiungere `data_ricezione DATE NULL`, `data_competenza_detrazione DATE NULL`.
2. `gestionale_auto.iva_regimi_veicoli`: aggiungere `identita_veicolo_verificata BOOLEAN NOT NULL DEFAULT FALSE`, `provenienza_verificata BOOLEAN NOT NULL DEFAULT FALSE`, `mancata_detraibilita_documentata BOOLEAN NOT NULL DEFAULT FALSE`, `tipologia_cedente VARCHAR(50) NULL`, `riferimento_prova VARCHAR(500) NULL`, `attestazione VARCHAR(1000) NULL`.
3. Nuova `gestionale_auto.iva_riconciliazioni_acconti`: colonne `id BIGINT AI PK`, `riga_acconto_id BIGINT NOT NULL FK iva_registrazioni_righe(id)`, `riga_finale_id BIGINT NOT NULL FK iva_registrazioni_righe(id)`, `veicolo_id BIGINT NOT NULL`, `imponibile_allocato DECIMAL(15,2)`, `imposta_allocata DECIMAL(15,2)`, `hash_operazione CHAR(64)`, `creata_da VARCHAR(150)`, `creata_il TIMESTAMP`; unique (riga_acconto_id,riga_finale_id) e hash; indici veicolo_id e riga_finale_id.
4. Nuova `gestionale_auto.iva_liquidazioni_rettifiche`: id, liquidazione_id FK, versione, periodo_dal/al, credito_precedente, saldo, importo_da_versare, credito_da_riportare, dati_snapshot LONGTEXT, hash_snapshot CHAR(64), motivo VARCHAR(1000), creata_da VARCHAR(150), creata_il; unique (liquidazione_id,versione); indici (periodo_dal,periodo_al) e (liquidazione_id,versione).
5. Nuova `gestionale_auto.iva_differimenti_trimestrali`: id, liquidazione_id FK, liquidazione_riscossione_id FK nullable, anno, trimestre, importo_periodo, importo_riportato, importo_aggregato, importo_da_versare, stato, codice_tributo nullable, scadenza nullable, liquidazioni_origine_json TEXT, hash_snapshot, creato_da, creato_il, modificato_il, versione; unique liquidazione_id; indici (anno,trimestre), (stato,scadenza).
6. Nuova `gestionale_auto.iva_riconciliazioni_annuali`: id, anno unique, saldo_dichiarazione, acconto_dichiarato, versamenti_periodici_dichiarati, riferimento_dichiarazione, hash_dichiarazione, stato, motivo_conferma, confermata_da/il, creata_da/il, modificata_il, versione; indice (stato,anno); aggiungere `interessi_dichiarazione DECIMAL(15,2) NULL`.
7. Nuova `gestionale_auto.iva_proposte_f24_annuali`: id, riconciliazione_annuale_id FK nullable, anno_riferimento, anno_base_calcolo, codice_tributo, metodo_calcolo, base_calcolo, percentuale_calcolo, importo_proposto, importo_gia_versato, riferimento_prova, hash_prova, chiave_idempotenza unique, chiave_univoca_tributo unique nullable, scadenza, creata_il; indice (anno_riferimento,codice_tributo).
8. Nuova `gestionale_auto.iva_proposte_f24`: id, liquidazione_id FK, chiave_idempotenza unique, codice_tributo, anno_riferimento, imposta_base, interessi, importo_totale, hash_liquidazione, creata_il; indice liquidazione_id. Additive columns: `scadenza DATE NULL`, `acconto_6035_applicato DECIMAL(15,2) NOT NULL DEFAULT 0.00`.
9. Nuova `gestionale_auto.iva_operazioni_idempotenti`: id, ambito VARCHAR(120), chiave VARCHAR(128), hash_richiesta CHAR(64), stato VARCHAR(20), tipo_risposta VARCHAR(255) nullable, risposta_json LONGTEXT nullable, creata_il, completata_il nullable; unique (ambito,chiave), index creata_il.
10. Nuova `gestionale_auto.iva_prove_pagamento_documento`: id, documento_id, data_pagamento, riferimento_transazione VARCHAR(160), sha256_prova CHAR(64), percorso_prova VARCHAR(500), operatore VARCHAR(150), creata_il; index (documento_id,data_pagamento).
11. Nuove `gestionale_auto.importazioni_zip_batch` e `gestionale_auto.importazioni_zip_batch_voci`: batch con hash_archivio unique, nome, dimensione, percorso, stato, contatori, lease_token/lease_scade_il, ultimo_errore, creato_da, timestamp e versione; voci con batch_id FK, percorso_entry, nome, sha256_entry, stato, importazione_id FK, errore, tentativi, timestamp/versione; unique (batch_id,percorso_entry), indici stato.
12. Nuova `gestionale_auto.importazioni_zip_orphan_scan`: id, operatore, creata_il, oggetti_scansionati, riferimenti_db, candidati_orfani, report_sha256, report_json LONGTEXT.

Nessuna di queste tabelle/colonne deve essere creata con ddl-auto in produzione. Prima di ogni approvazione servono verifica dello schema reale, DDL MySQL/TiDB compatibile, rollback, backup, stima lock/tempo e piano di rilascio separato.

## Esito implementativo fase 1

Per rispettare il vincolo "nessun nuovo schema" non è stato portato codice IVA che richieda le entità/colonne elencate. In particolare non sono stati copiati i servizi di rettifica, differimento, F24 annuale, ledger acconti, prove pagamento e idempotenza persistente. Le modifiche staging al servizio registrazione non sono state copiate integralmente perché usano i due nuovi campi data su `iva_registrazioni`; le modifiche a `LiquidazionePeriodicaIvaService` e `MovimentoF24Service` sono accoppiate ai nuovi repository/ledger.

Il parser ACI/PRA è privo di persistenza, ma non è stato copiato da solo: senza integrazione OCR nella pipeline main non abilita un flusso utente completo. La pipeline importazioni è intrecciata con controller, storage, coda e contratti già pubblicati su main; non si sostituisce in blocco.

Nessun DDL, nessuna variabile ambiente, nessuna modifica H2/seed/guard/workflow staging, nessuna modifica ai dati reali. Nessun merge su main.

## Verifiche ancora necessarie

- La suite CI della branch release deve passare dopo questo commit.
- Prima di un porting di sola logica senza schema: estrarre patch mirate per segno TD04/TD08/TD05/TD09 e protocolli; verificare che usino solo colonne già presenti e aggiungere test dedicati.
- La propagazione classificazione → registrazione richiede approvazione esplicita delle due colonne data oppure redesign su JSON già esistente.
- Rettifiche/differimenti/F24/acconti/idempotenza/ZIP batch rimangono dietro schema gate.
