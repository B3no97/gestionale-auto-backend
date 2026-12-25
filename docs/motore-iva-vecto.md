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

- `iva_configurazioni`: profilo fiscale corrente.
- `iva_configurazioni_storico`: versioni fiscali confermate e immutabili, ciascuna con decorrenza, metodo, periodicità ed eventuali estremi dell'opzione analitica.
- `iva_regimi_veicoli`: provenienza, trattamento e stato di verifica per veicolo.
- `iva_registrazioni`: bozza di registrazione collegata univocamente al documento.
- `iva_registrazioni_righe`: singoli riepiloghi IVA importati, con aliquota, natura, imponibile, imposta, esigibilità, trattamento fiscale, percentuale di detraibilità e snapshot originale.
- `iva_operazioni_margine`: acquisti, vendite, riparazioni, spese accessorie e rettifiche collegati al veicolo e al documento.
- `iva_operazioni_margine_eventi`: storico append-only di creazione, validazione e storno.
- `iva_calcoli_margine` e `iva_calcoli_margine_righe`: anteprime/conferme del calcolo globale o analitico, con righe per veicolo e snapshot delle operazioni sorgente.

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
- `GET /api/iva/margine/calcoli`
- `GET /api/iva/margine/calcoli/{id}`
- `POST /api/iva/margine/calcoli/bozza`
- `POST /api/iva/margine/calcoli/{id}/conferma`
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
3. Implementare motori distinti per margine globale e analitico, con regole fiscali versionate per data di efficacia.
4. Implementare registri, liquidazioni, riporti e riconciliazioni.
5. Generare i dati LIPE e l'esportazione secondo le specifiche ufficiali vigenti.
6. Verificare ogni periodo in parallelo con la contabilità del professionista prima dell'utilizzo fiscale.

Le bozze IVA vengono create solo su richiesta per documenti con riepiloghi IVA strutturati. I valori importati sono conservati come proposti dal documento e lo stato resta `DA_VERIFICARE`: non sono ancora scritture contabilizzate e non alimentano liquidazioni o LIPE. Gli atti PDF senza riepiloghi XML richiedono una futura maschera di registrazione manuale.

La creazione della bozza è idempotente per documento: una seconda richiesta restituisce la registrazione già presente, evitando duplicazioni.

La validazione è un controllo operativo dei dati, non una certificazione fiscale: richiede direzione, data e righe complete. Ogni creazione, modifica, validazione e riapertura registra utente, motivo e snapshot prima/dopo nella tabella `iva_registrazioni_eventi`. Le righe di una registrazione validata non possono essere modificate finché non viene riaperta; non esiste ancora la contabilizzazione in partita doppia.


## Registro delle operazioni del margine

Ogni operazione viene collegata a un'automobile e a un documento amministrativo. Sono distinte le tipologie acquisto, vendita, riparazione, spesa accessoria e rettifiche. Gli importi sono memorizzati al lordo e non vengono ricalcolati automaticamente a partire dal totale documento.

La registrazione nasce in stato `DA_VERIFICARE`. Per validarla è necessario che il veicolo abbia una classificazione fiscale validata come `REGIME_MARGINE`, con metodo globale o analitico esplicito, e che il tipo del documento sia coerente con l'operazione. Le duplicazioni per documento, veicolo e tipo sono bloccate. Le operazioni validate possono essere stornate con evento tracciato, non cancellate.

Questa fase raccoglie e valida i dati del registro, ma **non calcola ancora il margine né l'IVA**. Il metodo aziendale e la sua decorrenza restano da confermare; nessuna operazione alimenta liquidazioni o LIPE.

## Normativa versionata

La data dell'operazione determina la configurazione fiscale efficace e il riferimento normativo memorizzato. Le versioni confermate non possono essere sovrascritte: un cambio di regime/metodo richiede una nuova decorrenza, e un periodo IVA non può attraversare due configurazioni differenti.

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


## Calcolo del margine

Il calcolo è disponibile solo quando il profilo aziendale è confermato, il metodo è esplicito e la periodicità è nota. Se si seleziona il metodo analitico, la configurazione richiede data e riferimento documentale dell'opzione esercitata. I periodi devono coincidere con il mese o trimestre solare configurato.

- **Metodo globale:** aggrega acquisti, vendite, riparazioni, sole spese accessorie inerenti alla fase di acquisto/riattamento e rettifiche del periodo. Il margine netto è ridotto dell'eventuale margine negativo riportato dal periodo precedente. L'eccedenza negativa viene riportata al periodo successivo.
- **Metodo analitico:** per ogni veicolo venduto nel periodo, confronta il corrispettivo con il prezzo di acquisto, riparazioni, sole spese accessorie inerenti all'acquisto/riattamento e rettifiche riferibili a quel veicolo. Le perdite di un veicolo non compensano i margini positivi di altri veicoli e non vengono riportate.
- Per un margine lordo positivo, il sistema scorpora l'IVA inclusa applicando l'aliquota standard attualmente prevista per gli autoveicoli (22%); imponibile e imposta sono arrotondati a due decimali e la somma coincide con il margine lordo.
- Il calcolo non detrae l'IVA sugli acquisti, riparazioni e spese accessorie del regime del margine.
- Il primo calcolo globale richiede un margine negativo iniziale esplicito (anche zero) e la motivazione della verifica storica. I periodi globali successivi devono essere continui e riportano automaticamente l'eccedenza negativa precedente.
- Le anteprime salvano uno snapshot delle operazioni. La conferma è bloccata se i dati sorgente, il metodo o il riporto negativo precedente sono cambiati dopo la creazione. I calcoli confermati non si cancellano: possono essere stornati con motivazione; nel metodo globale gli storni devono seguire l'ordine cronologico inverso.

Il metodo globale è la modalità prevista per il commercio di veicoli usati dall'art. 143, comma 6, del Testo unico IVA, salva l'opzione per il metodo analitico. Poiché l'azienda non ha ancora confermato se abbia esercitato tale opzione, VECTO non seleziona automaticamente il metodo.

Il calcolo confermato del margine è un componente della futura liquidazione IVA; non è da solo una liquidazione, non genera F24 e non produce LIPE.


**Perimetro delle spese:** non ogni costo sostenuto sul veicolo riduce il margine. VECTO distingue le spese accessorie inerenti all'acquisto/riattamento dai costi relativi alla fase di vendita e dalle spese generali, che restano nel circuito IVA ordinario. La vecchia tipologia generica `SPESA_ACCESSORIA` non è più validabile: deve essere riclassificata. Per validare una spesa accessoria di acquisto è obbligatorio indicarne l'inerenza nel riferimento o nelle note.

Riferimenti interpretativi da tenere in considerazione:
- Cassazione n. 19725/2025: spese relative alla vendita e spese generali non vanno sottratte dal margine; https://www.eutekne.info/Sezioni/Art_1063991_spese_accessorie_relative_alla_vendita_del_bene_da_non_includere.aspx
- Circolare Ministeriale 177/E/1995, richiamata nella prassi sulle spese di acquisizione e riattamento.


Le operazioni del margine sono collegate ai calcoli che le hanno utilizzate. Dopo la conferma di un calcolo, le operazioni sorgente non possono essere modificate o stornate finché il calcolo non viene stornato. Analogamente, non si possono aggiungere operazioni retroattive a un periodo con calcolo confermato. Questo mantiene riconciliabile la catena documento → operazione → calcolo.
