# Ledger relazionale per allocazioni note credito: decisione tecnica

## Decisione per questo rilascio
Non sostituire ancora il JSON `revisioneIva.righe[].allocazioniOrigine` come fonte di verità. La revisione IVA è attualmente uno snapshot versionato dentro `DocumentoAmministrativo.datiEstratti`; le validazioni cumulative leggono note credito precedenti da tale snapshot, escludono documenti archiviati e registrazioni annullate/stornate, e richiedono lock pessimista sulle fatture origine. Una tabella parallela introdotta senza una transizione dual-write/read e un backfill verificabile creerebbe due fonti concorrenti e potrebbe alterare residui già approvati.

## Modello target additivo
Tabella proposta `iva_allocazioni_nota_credito`:
- id BIGINT PK;
- nota_credito_documento_id BIGINT NOT NULL;
- numero_riga_nota INT NOT NULL;
- documento_origine_id BIGINT NOT NULL;
- numero_riga_origine INT NOT NULL;
- imponibile DECIMAL(15,2) NOT NULL;
- imposta DECIMAL(15,2) NOT NULL;
- revisione_nota_hash CHAR(64) NOT NULL;
- revisione_origine_hash CHAR(64) NOT NULL;
- stato VARCHAR(20) NOT NULL (ATTIVA/STORNATA/ANNULLATA);
- creato_da VARCHAR(150) NOT NULL; creata_il DATETIME(6) NOT NULL.

Vincoli: UNIQUE(nota_credito_documento_id, numero_riga_nota, documento_origine_id, numero_riga_origine, revisione_nota_hash); indici su (documento_origine_id, numero_riga_origine, stato) e (nota_credito_documento_id, numero_riga_nota). Non aggiungere FK rigide finché il ciclo archiviazione/anagrafica e lo storico storni non è stato formalizzato.

## Protocollo transazionale richiesto
1. Bloccare con lock ordinato tutti i documenti origine (ID crescente).
2. Ricalcolare e confrontare hash degli snapshot origine e nota credito.
3. Leggere tutte le allocazioni attive della riga origine e calcolare residuo imponibile/imposta.
4. Verificare che la nuova allocazione non superi entrambi i residui e che la somma per riga nota coincida con gli importi della riga XML.
5. Scrivere allocazioni e snapshot JSON nella stessa transazione; in caso di divergenza rollback integrale.
6. Storni/annullamenti devono cambiare lo stato delle allocazioni con evento audit, mai cancellare righe.

## Piano di compatibilità
Fase A: migrazione additiva vuota e test H2/MySQL; parser dual-read che confronta JSON e ledger e blocca ogni divergenza. Fase B: backfill in dry-run con conteggi/hash e revisione umana; nessuna scrittura di dati reali senza autorizzazione. Fase C: dual-write atomico per nuove revisioni; monitoraggio divergenze. Fase D: solo dopo riconciliazione completa, ledger come fonte cumulativa primaria; mantenere JSON per audit e compatibilità API.

## Test preparatori obbligatori
- due note concorrenti sulla stessa riga origine: una sola può consumare il residuo disponibile;
- più allocazioni su documenti e righe diverse con somma esatta;
- superamento imponibile o imposta bloccato indipendentemente;
- nota archiviata, stornata o annullata esclusa dal residuo;
- snapshot origine modificato dopo preview: hash mismatch e rollback;
- riemissione sostitutiva non conteggiata come nota credito;
- migrazione H2 MODE=MySQL e rollback su schema sintetico;
- backfill dry-run idempotente, zero mutazioni e report hash.

## Motivo della mancata implementazione ora
Non è sicuro creare un ledger vuoto o attivare dual-write senza aver prima definito la semantica di revisione versionata, le transizioni di storno/annullamento e la procedura di backfill. L'attuale JSON resta compatibile e auditabile; il limite è documentato e il ledger è requisito pre-produzione, non dichiarato completato.
