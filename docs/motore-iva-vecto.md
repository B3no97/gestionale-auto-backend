# Motore IVA VECTO – fondamenta

## Stato iniziale

La configurazione iniziale di M&C Auto registra il regime del margine come ipotesi da verificare, non come trattamento fiscale confermato.

- Partita IVA: 02774460204.
- Regime fiscale ipotizzato: MARGINE.
- Metodo del margine: GLOBALE (indicato dall'azienda; da confermare documentalmente).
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
- `iva_registrazioni_righe`: singoli riepiloghi IVA importati, con aliquota, natura, imponibile, imposta, esigibilità, trattamento fiscale, percentuale di detraibilità e snapshot originale.
- `iva_operazioni_margine`: acquisti, vendite, riparazioni, spese accessorie e rettifiche collegati al veicolo e al documento.
- `iva_operazioni_margine_eventi`: storico append-only di creazione, validazione e storno.

Le tabelle sono create da Hibernate tramite le entità JPA. Le tabelle `admin_*` esistenti non vengono rinominate né modificate da questa fase.

## API

- `GET /api/iva/registro?dal=YYYY-MM-DD&al=YYYY-MM-DD` per consultare le righe validate e il riepilogo del periodo.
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
- `GET /api/iva/margine/operazioni`
- `GET /api/iva/veicoli/{autoId}/margine`
- `POST /api/iva/margine/operazioni`
- `POST /api/iva/margine/operazioni/{id}/valida`
- `POST /api/iva/margine/operazioni/{id}/storna`
- `GET /api/iva/margine/operazioni/{id}/eventi`

Le API ereditano l'autenticazione JWT già applicata a tutte le rotte non pubbliche.

## Fasi successive

1. Importare in modo tipizzato le righe `DatiRiepilogo` e i dati documento dalla FatturaPA.
2. Introdurre registrazioni IVA e righe contabili, senza usare il solo totale documento.
3. Completare il motore del margine globale e, in un modulo separato, il metodo analitico, con regole fiscali versionate per data di efficacia.
4. Implementare registri, liquidazioni, riporti e riconciliazioni.
5. Generare i dati LIPE e l'esportazione secondo le specifiche ufficiali vigenti.
6. Verificare ogni periodo in parallelo con la contabilità del professionista prima dell'utilizzo fiscale.

Le bozze IVA vengono create solo su richiesta per documenti con riepiloghi IVA strutturati. I valori importati sono conservati come proposti dal documento e lo stato resta `DA_VERIFICARE`: non sono ancora scritture contabilizzate e non alimentano liquidazioni o LIPE. Gli atti PDF senza riepiloghi XML richiedono una futura maschera di registrazione manuale.

La creazione della bozza è idempotente per documento: una seconda richiesta restituisce la registrazione già presente, evitando duplicazioni.

La validazione è un controllo operativo dei dati, non una certificazione fiscale: richiede direzione, data e righe complete. Ogni creazione, modifica, validazione e riapertura registra utente, motivo e snapshot prima/dopo nella tabella `iva_registrazioni_eventi`. Le righe di una registrazione validata non possono essere modificate finché non viene riaperta; non esiste ancora la contabilizzazione in partita doppia.


## Registro delle operazioni del margine

Ogni operazione viene collegata a un'automobile e a un documento amministrativo. Sono distinte le tipologie acquisto, vendita, riparazione, spesa accessoria, rettifiche da nota di credito e integrazioni da nota di debito. Gli importi sono memorizzati al lordo e non vengono ricalcolati automaticamente a partire dal totale documento.

La registrazione nasce in stato `DA_VERIFICARE`. Per validarla è necessario che il veicolo abbia una classificazione fiscale validata come `REGIME_MARGINE`, con metodo globale o analitico esplicito, e che il tipo del documento sia coerente con l'operazione. Le duplicazioni per documento, veicolo e tipo sono bloccate. Le operazioni validate possono essere stornate con evento tracciato, non cancellate.

Questa fase raccoglie e valida i dati del registro. Il prospetto di simulazione del margine globale è disponibile tramite `GET /api/iva/margine/liquidazione?dal=YYYY-MM-DD&al=YYYY-MM-DD`: richiede configurazione aziendale confermata, metodo globale e periodicità mensile o trimestrale. Include acquisti, vendite, riparazioni, spese accessorie, rettifiche e riporto dell'eccedenza negativa calcolata sui periodi precedenti. Considera solo operazioni validate con snapshot del metodo globale e restituisce il dettaglio documentale.

Il prospetto non è una liquidazione IVA ufficiale. Calcola l'imposta inclusa nel margine positivo ripartendo il margine tra le aliquote in proporzione ai corrispettivi di vendita per aliquota, con percentuali arrotondate a due decimali e conguaglio sulla quota di maggior importo. Scorpora imponibile e imposta da ciascuna quota lorda. Le esportazioni e le altre operazioni non imponibili, che richiedono determinazione analitica separata e l'esclusione dei relativi costi dal calcolo globale, non sono ancora gestite e devono essere escluse da questo motore. Le operazioni di riparazione e accessorie sono esposte separatamente e incluse nel costo secondo le istruzioni del metodo globale. Le vendite XML con riepiloghi IVA sono ammesse al registro solo se riportano la natura N5; le nature non imponibili e le vendite con IVA ordinaria vengono bloccate. Prima dell'uso fiscale occorre completare la gestione delle aliquote/margini per aliquota, delle operazioni particolari, dei registri obbligatori, delle chiusure e delle riconciliazioni.

## Normativa versionata

La data dell'operazione determina il riferimento normativo memorizzato:

- fino al 31/12/2026: D.L. 41/1995, art. 36 per la base imponibile e art. 38 per fatturazione/registro;
- dal 01/01/2027: D.Lgs. 10/2026, art. 143 per la base imponibile e art. 145 per fatturazione/registro.

Il Testo unico IVA decorre dal 01/01/2027 (art. 171); l'art. 143 riprende la disciplina del margine e il comma 6 prevede la determinazione globale per il commercio di veicoli usati, salva l'opzione per il metodo del comma 1. VECTO conserva quindi il metodo come dato esplicito e non lo deduce solo dalla descrizione aziendale.

Riferimenti ufficiali:
- Normattiva, D.Lgs. 19 gennaio 2026 n. 10, art. 171: https://www.normattiva.it/atto/caricaDettaglioAtto?atto.codiceRedazionale=26G00022
- Dipartimento Giustizia Tributaria, art. 143: https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+143
- Dipartimento Giustizia Tributaria, art. 145: https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+145

Il passaggio di riferimenti normativi è gestito per data di operazione, non con una sostituzione retroattiva delle registrazioni 2026.


## Classificazione delle righe IVA e registro operativo

Ogni riga importata nasce con trattamento `DA_VERIFICARE`. Prima di validare la registrazione, l'operatore deve classificare ciascuna riga come ordinaria, esente, non imponibile, fuori campo, regime del margine, reverse charge o altro. Per ogni riga di acquisto deve inoltre indicare la percentuale di detraibilità, anche quando pari a zero.

Il registro operativo `GET /api/iva/registro` considera esclusivamente registrazioni validate. Espone le righe originali e riepiloga imponibili documentali non-margine, imposta acquisti, IVA detraibile per le righe ordinarie, imposta vendite ordinarie e totale dei riepiloghi delle vendite in regime del margine. Quest'ultimo totale **non è il margine imponibile** e non viene utilizzato per calcolare l'IVA del margine.

Il calcolo automatico della detraibilità è limitato alle righe classificate `ORDINARIO`; reverse charge, regimi speciali, rettifiche e operazioni marginali richiedono motori dedicati. Il registro non è ancora una liquidazione IVA e non produce LIPE.


## Simulazione del margine globale

Il servizio `MargineGlobaleService` produce un prospetto mensile o trimestrale read-only. Per il periodo richiesto:
- somma i corrispettivi di vendita;
- somma acquisti, riparazioni e spese accessorie;
- tratta le note di credito come riduzione di acquisti o corrispettivi e le note di debito come integrazione di acquisti o corrispettivi;
- calcola il margine del periodo e sottrae l'eccedenza negativa riportata;
- espone il margine positivo lordo o l'eccedenza negativa da riportare.

Il riporto è ricostruito ricalcolando in sequenza i periodi precedenti sulla base delle operazioni attualmente validate. Non esiste ancora una chiusura immutabile del periodo: lo storno di un'operazione storica può quindi modificare anche i prospetti successivi. La risposta contiene un'avvertenza esplicita e non calcola l'IVA dovuta. Il prospetto è un controllo gestionale, non una dichiarazione o liquidazione ufficiale.


## Chiusura e conferma dei periodi del margine globale

La tabella `iva_liquidazioni_margine_globale` conserva la bozza e lo snapshot del prospetto di ciascun periodo. Le API sono:
- `GET /api/iva/margine/liquidazioni`: elenco delle chiusure;
- `POST /api/iva/margine/liquidazioni/bozza`: crea una bozza per un mese o trimestre completo;
- `POST /api/iva/margine/liquidazioni/{id}/conferma`: conferma la chiusura e congela il periodo.
- `POST /api/iva/margine/liquidazioni/{id}/annulla`: annulla una bozza non confermata, con motivazione e autore tracciati.

La prima chiusura richiede un riporto negativo iniziale esplicito, anche pari a zero, da riconciliare con la contabilità precedente. Dai periodi successivi il riporto viene preso esclusivamente dalla chiusura immediatamente precedente, che deve essere confermata; non sono ammessi salti di periodo né sovrapposizioni.

La chiusura è impedita se nel periodo esistono operazioni ancora da verificare. Una bozza errata può essere annullata con motivazione; il periodo torna disponibile per una nuova bozza. Dopo la conferma non è possibile validare, stornare o inserire operazioni con data appartenente al periodo chiuso. Le correzioni successive devono essere registrate nel periodo aperto, conservando la storia.

La conferma salva uno snapshot dei dati utilizzati. Non esiste una riapertura distruttiva della chiusura: eventuali rettifiche sono nuove operazioni in periodi successivi. La chiusura congela il prospetto gestionale, ma **non costituisce ancora liquidazione IVA ufficiale**, non calcola l'imposta sul margine e non alimenta LIPE.


## Ripartizione del margine per aliquota

Ogni operazione di vendita e ogni relativa rettifica richiede l'aliquota IVA applicabile al margine, memorizzata sull'operazione e inclusa nello snapshot della chiusura. Per le fatture XML, il servizio verifica che i riepiloghi siano coerenti con la natura N5 del regime del margine; le operazioni con altre nature o IVA ordinaria vengono rifiutate perché non ancora gestite.

Quando il margine globale dopo il riporto è positivo, il motore:
1. raggruppa i corrispettivi netti per aliquota, includendo note di credito e note di debito;
2. calcola il peso percentuale dei corrispettivi di ciascuna aliquota sul totale;
3. arrotonda le percentuali a due decimali e assegna il residuo alla quota con i corrispettivi maggiori;
4. ripartisce il margine lordo secondo tali percentuali;
5. scorpora l'IVA da ciascuna quota lorda con la formula aliquota/(100 + aliquota), arrotondando imponibile e imposta ai centesimi.

Il prospetto espone margine lordo, imponibile e imposta per aliquota. Non gestisce ancora operazioni non imponibili/esportazioni, regimi ordinari o rettifiche complesse riferite a periodi e aliquote differenti: in questi casi il calcolo deve essere bloccato o verificato separatamente prima di ogni adempimento.


## Liquidazione IVA periodica gestionale

Il servizio `LiquidazionePeriodicaIvaService` crea bozze e conferma liquidazioni mensili/trimestrali tramite:
- `GET /api/iva/liquidazioni-periodiche`;
- `POST /api/iva/liquidazioni-periodiche/bozza`;
- `POST /api/iva/liquidazioni-periodiche/{id}/conferma`;
- `POST /api/iva/liquidazioni-periodiche/{id}/annulla`.

Il prospetto somma l'IVA sulle vendite ordinarie e l'IVA sul margine globale confermato, sottrae l'IVA detraibile degli acquisti e il credito precedente, quindi determina importo teorico da versare o credito da riportare. Il credito della prima liquidazione deve essere inserito e riconciliato con la contabilità precedente, verificando il periodo di origine e le eventuali compensazioni già utilizzate; nei periodi successivi è ereditato automaticamente dalla liquidazione immediatamente precedente confermata.

La liquidazione è bloccata se ci sono registrazioni IVA o operazioni del margine da verificare, oppure se le operazioni a margine non hanno una chiusura confermata. La conferma salva uno snapshot e blocca modifiche, validazioni e riaperture delle registrazioni IVA con data nel periodo chiuso. Le bozze possono essere annullate con motivazione.

Questo modulo è un prospetto gestionale in evoluzione: non tratta ancora tutti i casi di reverse charge, split payment, rettifiche/compensazioni particolari, versamenti F24, operazioni non imponibili/esportazioni e ogni quadro LIPE. Non va usato come liquidazione ufficiale finché tali componenti non sono implementate e verificate.
