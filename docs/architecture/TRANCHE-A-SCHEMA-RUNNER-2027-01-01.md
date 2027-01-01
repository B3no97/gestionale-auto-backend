# VECTO — tranche A: runner schema additivo completo

## Ambito DDL
Runner applicativo prima della costruzione di EntityManagerFactory. Oggetti approvati nella matrice Fase 1:
- iva_registrazioni: data_ricezione, data_competenza_detrazione.
- iva_regimi_veicoli: sei campi evidenza (identita_veicolo_verificata, provenienza_verificata, mancata_detraibilita_documentata, tipologia_cedente, riferimento_prova, attestazione).
- iva_riconciliazioni_acconti: FK righe registrazione, unique coppia acconto/finale e hash, indici veicolo e riga finale.
- iva_liquidazioni_rettifiche: FK liquidazione, unique liquidazione/versione, indice periodo.
- iva_differimenti_trimestrali: FK liquidazione origine/recupero, unique liquidazione, indici anno/trimestre e stato/scadenza.
- iva_riconciliazioni_annuali: unique anno, indice stato/anno e interessi_dichiarazione.
- iva_proposte_f24: FK liquidazione, unique chiave idempotenza, indice liquidazione, scadenza e acconto_6035_applicato.
- iva_proposte_f24_annuali: FK riconciliazione, unique chiave idempotenza e chiave tributo nullable, indice anno/codice tributo.
- iva_operazioni_idempotenti: unique ambito/chiave e indice creazione.
- iva_prove_pagamento_documento: indice documento/data pagamento.
- importazioni_zip_batch: unique hash archivio e indice stato/data.
- importazioni_zip_batch_voci: FK batch e importazione documentale, unique batch/percorso entry e indice batch/stato.
- importazioni_zip_orphan_scan.

Nessun servizio fiscale, repository o mapping JPA è portato in questa tranche.

## Esecuzione
Il runner legge Connection.getCatalog(), usa tale catalogo per interrogare JDBC metadata, seleziona risorse SQL TiDB/H2 e usa identificatori tra backtick. Le tabelle vengono create con CREATE TABLE IF NOT EXISTS; colonne e indici sono protetti da controlli JDBC metadata prima dell'ALTER/CREATE. Nessuna tabella storico e nessun catalogo hardcoded. Le FK dipendono dalle tabelle core già previste dalla matrice: iva_registrazioni_righe, iva_liquidazioni_periodiche, importazioni_documentali.

## Ordine di avvio e ddl-auto
Il bean migration è una dipendenza esplicita di entityManagerFactory e completa il DDL prima che Hibernate costruisca il modello. spring.jpa.hibernate.ddl-auto resta invariato (update) per non modificare in questa tranche il bootstrap delle entità preesistenti. Residuo: Hibernate può ancora creare/aggiornare oggetti mappati fuori dal perimetro del runner. Disattivare update richiede inventario completo del mapping legacy e test bootstrap dell'intero contesto.

## Idempotenza e concorrenza
La seconda esecuzione non ripete ALTER/CREATE INDEX e CREATE TABLE è IF NOT EXISTS. Il controllo metadata seguito dal CREATE non è una lock distribuita: durante la prima applicazione avviare una sola istanza. Hardening multiistanza richiede lock MySQL/TiDB.

## Rollback
Nessuna operazione distruttiva o riscrittura. Per rollback applicativo ripristinare il precedente artefatto; le colonne e tabelle additive restano vuote/inerti. Non eseguire DROP automatici: rimozione separata con backup, verifica assenza dati e autorizzazione esplicita.

## Test
Test H2 verificano preservazione dati, creazione di tutte le tabelle/colonne/indici approvati, catalogo JDBC corrente e seconda esecuzione idempotente. Nessuna connessione a TiDB.