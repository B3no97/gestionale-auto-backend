# VECTO — tranche A: runner schema additivo

## Ambito
Questa tranche installa un runner applicativo prima della costruzione dell'EntityManagerFactory e migra esclusivamente:
- `iva_registrazioni.data_ricezione`, `data_competenza_detrazione`;
- `iva_regimi_veicoli.identita_veicolo_verificata`, `provenienza_verificata`, `mancata_detraibilita_documentata`, `tipologia_cedente`, `riferimento_prova`, `attestazione`;
- tabelle `iva_operazioni_idempotenti`, `iva_prove_pagamento_documento`, `importazioni_zip_orphan_scan` e i rispettivi indici.

Sono oggetti approvati nella matrice Fase 1. Le tabelle di allocazione acconti, rettifiche, differimenti, riconciliazioni annuali, proposte F24 e ZIP batch non sono incluse in questa tranche: richiedono la successiva tranche DDL con verifica puntuale delle FK/indici e test specifici. Nessun servizio o mapping JPA è portato.

## Esecuzione
Il runner legge `Connection.getCatalog()`, usa tale catalogo per interrogare JDBC metadata, seleziona risorse SQL TiDB/H2 e usa identificatori SQL tra backtick. Le tabelle vengono create con `CREATE TABLE IF NOT EXISTS`; colonne e indici sono protetti da controlli JDBC metadata prima dell'ALTER/CREATE. Non viene creata una tabella di storico. Nessun nome catalogo è hardcoded nel DDL.

## Ordine di avvio e ddl-auto
Il bean migration è una dipendenza esplicita di `entityManagerFactory`, quindi completa il DDL prima che Hibernate costruisca il modello. La proprietà globale `spring.jpa.hibernate.ddl-auto` resta invariata (`update`) per non modificare in questa tranche il bootstrap delle entità preesistenti. Residuo: Hibernate può ancora creare/aggiornare oggetti mappati fuori dal perimetro del runner. La disattivazione di `update` richiede un inventario completo del mapping legacy e un test di bootstrap dell'intero contesto.

## Idempotenza e concorrenza
La seconda esecuzione non ripete ALTER/CREATE INDEX e CREATE TABLE è IF NOT EXISTS. Il controllo metadata seguito dal CREATE non è una lock distribuita: avviare una sola istanza durante la prima applicazione della tranche. Un successivo hardening può aggiungere lock MySQL/TiDB prima di rollout multiistanza.

## Rollback
Non sono previste operazioni distruttive o riscritture. Per rollback applicativo si può ripristinare il precedente artefatto; le colonne e tabelle additive restano vuote/inerti. Non eseguire DROP automatici: rimuoverle richiede una procedura separata con backup, verifica di assenza dati e autorizzazione esplicita.

## Test
Test H2 verificano preservazione della riga preesistente, creazione degli oggetti elencati, indici, uso del catalogo JDBC e seconda esecuzione idempotente. Il test non si connette a TiDB.
