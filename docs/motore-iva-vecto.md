# Motore IVA VECTO – fondamenta

## Stato iniziale

La configurazione iniziale di M&C Auto registra il regime del margine come ipotesi da verificare, non come trattamento fiscale confermato.

- Partita IVA: 02774460204.
- Regime fiscale ipotizzato: MARGINE.
- Metodo del margine: DA_VERIFICARE.
- Periodicità IVA: DA_VERIFICARE.
- Stato configurazione: DA_CONFERMARE.

La configurazione singleton è intenzionale: il gestionale attualmente opera per una sola impresa. Se VECTO diventerà multi-azienda, questa configurazione dovrà essere collegata a un'entità azienda.

## Principi

1. Il regime fiscale dell'impresa non determina automaticamente il trattamento di ogni documento o veicolo.
2. Ogni veicolo deve avere una classificazione fiscale individuale, collegata alla documentazione di acquisto.
3. Una classificazione DA_VERIFICARE non può alimentare calcoli IVA definitivi.
4. La validazione richiede provenienza, trattamento, metodo coerente e riferimento documentale.
5. Il dato estratto dal documento resta distinto dalla classificazione fiscale confermata dall'operatore.
6. Nessun calcolo del margine globale o analitico viene attivato finché metodo, decorrenza e regole applicabili non sono stati verificati con il professionista incaricato.

## Tabelle iniziali

- `iva_configurazioni`: profilo fiscale aziendale e decorrenza.
- `iva_regimi_veicoli`: provenienza, trattamento e stato di verifica per veicolo.
- `iva_registrazioni`: bozza di registrazione collegata univocamente al documento.
- `iva_registrazioni_righe`: singoli riepiloghi IVA importati, con aliquota, natura, imponibile, imposta, esigibilità e snapshot originale.

Le tabelle sono create da Hibernate tramite le entità JPA. Le tabelle `admin_*` esistenti non vengono rinominate né modificate da questa fase.

## API

- `GET /api/iva/registrazioni`
- `GET /api/iva/documenti/{documentoId}/registrazione`
- `POST /api/iva/documenti/{documentoId}/registrazione/bozza`
- `PUT /api/iva/registrazioni/{id}` per correggere data, direzione e valori delle righe in bozza.
- `POST /api/iva/registrazioni/{id}/valida` per validare una bozza completa.
- `POST /api/iva/registrazioni/{id}/riapri` per riaprire una registrazione validata non ancora contabilizzata.
- `GET /api/iva/registrazioni/{id}/eventi` per consultare lo storico.
- `GET /api/iva/configurazione`
- `PUT /api/iva/configurazione`
- `GET /api/iva/veicoli`
- `GET /api/iva/veicoli/{autoId}/regime`
- `PUT /api/iva/veicoli/{autoId}/regime`

Le API ereditano l'autenticazione JWT già applicata a tutte le rotte non pubbliche.

## Fasi successive

1. Importare in modo tipizzato le righe `DatiRiepilogo` e i dati documento dalla FatturaPA.
2. Introdurre registrazioni IVA e righe contabili, senza usare il solo totale documento.
3. Implementare motori distinti per margine globale e analitico, con regole fiscali versionate per data di efficacia.
4. Implementare registri, liquidazioni, riporti e riconciliazioni.
5. Generare i dati LIPE e l'esportazione secondo le specifiche ufficiali vigenti.
6. Verificare ogni periodo in parallelo con la contabilità del professionista prima dell'utilizzo fiscale.

Le bozze IVA vengono create solo su richiesta per documenti con riepiloghi IVA strutturati. I valori importati sono conservati come proposti dal documento e lo stato resta `DA_VERIFICARE`: non sono ancora scritture contabilizzate e non alimentano liquidazioni o LIPE. Gli atti PDF senza riepiloghi XML richiedono una futura maschera di registrazione manuale.

La creazione della bozza è idempotente per documento: una seconda richiesta restituisce la registrazione già presente, evitando duplicazioni.

La validazione è un controllo operativo dei dati, non una certificazione fiscale: richiede direzione, data e righe complete. Ogni creazione, modifica, validazione e riapertura registra utente, motivo e snapshot prima/dopo nella tabella `iva_registrazioni_eventi`. Le righe di una registrazione validata non possono essere modificate finché non viene riaperta; non esiste ancora la contabilizzazione in partita doppia.
