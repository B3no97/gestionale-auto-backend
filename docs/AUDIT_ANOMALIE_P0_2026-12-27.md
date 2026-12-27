# Audit anomalie VECTO — P0 — 27 dicembre 2026

## Ambito e sicurezza
Audit statico dei repository e test sintetici su H2/Mockito. Nessun accesso a TiDB, Render, dati reali o frontend main. Le anomalie runtime vengono calcolate da `GET /api/audit/anomalie?dal=YYYY-MM-DD&al=YYYY-MM-DD` in sola lettura.

## Cause accertate e correzioni

| Codice | Causa | Correzione in questo intervento | Stato |
|---|---|---|---|
| P0-01 Revisione IVA 0/error ma completata | La UI aggregava in un'unica Promise anche documenti, veicoli e regole; il fallimento di un endpoint accessorio poteva far fallire l'intero caricamento. Gli snapshot senza riepiloghi venivano confusi con quadrature non coerenti. | `Promise.allSettled`, esito di caricamento separato dagli esiti fiscali, protezione contro risposte fuori ordine; stato `NON_RIANALIZZABILE` distinto. | Corretto nel codice; test CI da completare |
| P0-02 Periodo T4 2027 vs T3 | Preferenza locale e query URL potevano partire da valori diversi; richieste lente di un periodo potevano sovrascrivere i risultati del periodo selezionato successivamente. | URL prioritario sulla preferenza locale; token monotono delle richieste; periodo inizializzato prima del primo caricamento. | Corretto nel codice; test CI da completare |
| P0-03 Coda 100 include registrate/archiviate | Repository restituiva gli ultimi 100 record senza filtro di stato. | La coda operativa interroga solo `DA_REVISIONARE` e `ERRORE`; storico `REGISTRATA`/`ARCHIVIATA` escluso. | Corretto nel codice; test sintetico aggiunto |
| P0-04 Catena documento → IVA → contabilità disconnessa | I moduli espongono servizi e record distinti; il solo documento acquisito non prova la presenza di registrazione IVA validata e prima nota contabilizzata. | Audit incrociato per documento e blocco della chiusura periodo se manca una delle due relazioni. Non viene creata alcuna scrittura automatica in questo intervento. | Blocco implementato; raccordo storico da completare |
| P0-05 Vendita senza controparte | `DocumentoAmministrativo.anagrafica` è opzionale e la revisione non la rendeva obbligatoria per una vendita. | Revisione IVA vendita rifiutata se manca la controparte; audit segnala gli ID coinvolti. | Corretto nel codice; test sintetico aggiunto |
| P0-06 Chiusura periodo vuoto | Il controllo di chiusura verificava solo l'assenza di bozze. | Chiusura bloccata senza scritture contabilizzate e con fatture/note senza registrazione IVA validata o prima nota contabilizzata. | Corretto nel codice; test sintetici aggiunti |

## Anomalie rilevate dal nuovo audit read-only
L'endpoint produce indicatori per periodo e segnala:
- vendite senza controparte;
- documenti fiscali senza registrazione IVA;
- documenti fiscali senza prima nota contabilizzata;
- documenti fiscali senza partita cliente/fornitore collegata alla controparte;
- documenti N5 senza operazione margine collegata;
- assenza di scritture contabilizzate;
- anagrafiche senza ruolo cliente;
- disallineamento temporale documenti/veicoli (indicatore da verificare, non prova di errore);
- assenza del registro protocolli;
- rimanenze non riconciliate;
- autorizzazioni granulari, audit centralizzato, export e conservazione ancora incompleti.
Mostra inoltre la separazione tra coda pendente ed elementi storici.

## Anomalie residue / non corrette automaticamente
1. I documenti di ottobre e i veicoli di novembre-dicembre richiedono riconciliazione documentale e temporale puntuale: l'audit segnala la disgiunzione delle date, ma non sposta date né inventa collegamenti.
2. Il registro margine non viene alimentato automaticamente dai documenti N5: l'audit individua i documenti senza operazione collegata. Per ogni movimento servono veicolo, provenienza, mancata detrazione e prova.
3. Protocolli documentali progressivi assenti.
4. Rimanenze e valorizzazione inventario non riconciliate con la contabilità.
5. Le anagrafiche devono includere controparti clienti e ruoli multipli; non viene creato un cliente fittizio per la vendita.
6. Il partitario viene considerato raccordato solo se una riga di prima nota contabilizzata richiama la stessa anagrafica su un conto con partitario; i casi storici senza collegamento restano bloccati.
7. Partitario e scadenziario non vengono popolati artificialmente: richiedono registrazioni e partite effettive.
8. Ruoli granulari, audit centralizzato immutabile, export e policy di conservazione richiedono un progetto dedicato. L'audit endpoint è un controllo applicativo read-only, non sostituisce tali funzioni.
8. Il raccordo IVA/contabilità resta manuale/controllato tramite i servizi esistenti: questo intervento impedisce di dichiarare chiuso il periodo in presenza di collegamenti mancanti, ma non automatizza registrazioni, liquidazioni o contabilizzazioni.

## Procedura di verifica per Muse
1. Selezionare il trimestre corretto e verificare che URL, selettore e date dal/al coincidano.
2. Eseguire la revisione IVA e controllare che `documentiElaborati` corrisponda a `totaleDocumenti`; quadrature e caricamento devono essere letti separatamente.
3. Controllare la coda: devono comparire solo importazioni `DA_REVISIONARE` o `ERRORE`; consultare lo storico separatamente.
4. Eseguire l'audit read-only e lavorare sugli ID elencati, senza cancellazioni o reimport.
5. Collegare la vendita alla controparte corretta e verificare la catena documento → registrazione IVA validata → prima nota contabilizzata.
6. Per N5, raccogliere prove e collegare manualmente il veicolo; non creare operazioni margine automatiche.
7. Tentare la chiusura solo dopo avere risolto i blocchi restituiti dal backend.

## Non eseguito
Nessuna lettura/scrittura TiDB, nessuna validazione o conferma reale, nessuna liquidazione/contabilizzazione, nessun intervento su frontend main, nessun deploy backend Render.
