# Requisito di prodotto: automazione end-to-end di VECTO

## Principio guida

VECTO deve automatizzare per impostazione predefinita le attività amministrative e contabili ripetitive. L'inserimento manuale non deve essere il flusso ordinario: l'utente deve intervenire principalmente sulle eccezioni, sui dati mancanti o contraddittori e sulle decisioni fiscali non determinabili con sufficiente certezza.

L'obiettivo non è aggiungere schermate per chiedere più dati all'utente, ma riutilizzare i documenti originali, le anagrafiche, i veicoli, le registrazioni pregresse e le regole aziendali per completare automaticamente il lavoro.

## Flusso automatico desiderato

### 1. Acquisizione e archivio
- Importazione di singoli XML, PDF e archivi ZIP.
- Conservazione del documento originale e dello snapshot completo dei dati estratti.
- Riconoscimento automatico di documento, direzione, data, numero, imponibili, imposte, ritenute, pagamenti, scadenze e soggetti.
- Rilevamento dei duplicati tramite identificativi fiscali, numero documento, data e impronta del file.
- Gestione dei lotti multi-fattura senza perdere gli elementi non ancora registrati.

### 2. Riconoscimento delle controparti
- Identificazione primaria tramite partita IVA o codice fiscale normalizzati.
- Riutilizzo dell'anagrafica già esistente quando l'identificativo fiscale coincide.
- Creazione automatica dell'anagrafica quando l'identificativo fiscale è univoco e i dati sono coerenti.
- Aggiornamento prudente dei dati descrittivi senza sovrascrivere valori verificati con dati OCR incerti.
- Se gli identificativi non coincidono, risultano in conflitto o mancano, il documento resta acquisito e viene messo nella coda eccezioni.
- Il nome da solo non deve essere sufficiente per unire anagrafiche diverse.

### 3. Riconoscimento dei veicoli
- Collegamento automatico per VIN/telaio esatto; targa come criterio secondario e soggetto a controllo in caso di ambiguità.
- Riconoscimento della relazione tra atto di acquisto, fatture di riparazione, spese accessorie e successiva vendita.
- Riutilizzo dello storico veicolo per recuperare regime IVA, provenienza e operazioni già registrate.
- Nessun collegamento automatico quando ci sono più veicoli candidati o identificativi discordanti.

### 4. Classificazione amministrativa e fiscale
- Riconoscimento del tipo operazione e del trattamento IVA congiuntamente ai dati del documento e alla classificazione del veicolo.
- Riutilizzo delle regole già approvate per la stessa controparte, tipologia e schema documentale.
- Separazione tra regime IVA globale del margine, IVA ordinaria, non imponibilità, esenzione, reverse charge e altre fattispecie.
- Per il margine globale, le operazioni devono alimentare il motore dedicato di calcolo del margine; non si deve dedurre l'IVA da assoggettare a margine dalla sola descrizione testuale della fattura.
- La presenza di informazioni incomplete o non coerenti impedisce la contabilizzazione automatica, non l'acquisizione del documento.

### 5. Contabilizzazione automatica
- Il motore seleziona la causale in base a tipo documento, controparte, tipo operazione, conto/partitario e regole già validate.
- I dati quantitativi provengono dagli importi estratti dal documento e dai moduli IVA/veicolo; non sono inventati o ricostruiti con arrotondamenti nascosti.
- Le scritture devono essere sempre in partita doppia, quadrate al centesimo e collegate al documento originale.
- L'autocontabilizzazione deve essere attivabile per regole ripetitive già validate e applicabile soltanto a corrispondenze ad alta affidabilità.
- Le prime occorrenze di una nuova casistica devono essere sottoposte a verifica. Le conferme ripetute possono elevare la regola al livello di automazione.
- L'automazione si blocca in presenza di periodo chiuso, duplicato, dati mancanti, disallineamenti, controparte incerta, veicolo non identificato o trattamento fiscale non verificato.

### 5.1 Autocontabilizzazione delle causali validate

- Ogni causale resta in modalità proposta/bozza per impostazione predefinita.
- L'autocontabilizzazione può essere abilitata esplicitamente soltanto su una causale associata a una controparte specifica già identificata; le causali generiche non possono contabilizzare definitivamente.
- Quando la causale specifica è selezionata senza ambiguità, VECTO genera la bozza e la sottopone ai controlli già previsti per la contabilizzazione: quadratura, almeno due righe, periodo aperto e conti attivi e movimentabili.
- La contabilizzazione definitiva avviene in una transazione distinta dalla generazione della bozza: se un controllo fallisce, la bozza rimane disponibile per la revisione e l'esito del documento viene marcato come eccezione.
- Il lock pessimista sulla prima nota impedisce la contabilizzazione concorrente della stessa bozza.
- L'abilitazione è memorizzata sulla causale e viene mantenuta quando un client precedente non invia il nuovo campo durante un aggiornamento.
- Le causali generiche e le nuove casistiche rimangono sempre soggette a verifica; l'abilitazione deve essere una scelta consapevole dopo aver validato la regola.

### 6. Pagamenti e riconciliazioni
- Estrazione automatica di modalità, importi e scadenze dai documenti.
- Collegamento automatico degli incassi e pagamenti tramite importo, data, riferimento, controparte e conto bancario.
- Riconciliazione uno-a-uno o parziale, conservando il residuo aperto.
- Nessuna chiusura automatica di partite quando esistono più abbinamenti plausibili.

### 7. Controlli e coda eccezioni
- Ogni documento deve avere uno stato di elaborazione e una motivazione chiara quando il flusso si ferma.
- Le eccezioni devono essere raggruppate per azione richiesta, evitando di chiedere nuovamente dati già disponibili.
- L'utente deve poter correggere una singola informazione e lasciare che VECTO ricalcoli automaticamente i passaggi dipendenti.
- Ogni correzione deve essere registrata come evento di audit e, quando appropriato, trasformata in una regola riutilizzabile.

## Modalità operative

- **Automatico:** dati identificati, regola approvata, controlli superati; il sistema completa i passaggi autorizzati senza chiedere input.
- **Automatico con verifica finale:** VECTO prepara tutti i dati e le scritture; l'utente deve solo confermare il risultato complessivo.
- **Eccezione:** VECTO richiede esclusivamente il dato che non riesce a determinare o la decisione non delegabile.
- **Bloccato:** operazione non eseguibile per conflitto, duplicato, periodo chiuso o violazione di controllo; viene mostrata la motivazione.

La modalità automatica deve diventare progressivamente prevalente con l'accumularsi di regole aziendali approvate.

## Requisiti non negoziabili

- Tracciabilità completa di origine, regola, versione, utente e data di ogni elaborazione.
- Ripetibilità e idempotenza: lo stesso documento non deve generare doppie registrazioni.
- Correzioni tramite storni e nuove registrazioni, senza modifiche non tracciate alle scritture definitive.
- Conservazione dei documenti originali e dei dati estratti.
- Possibilità di ricostruire perché il sistema ha scelto una determinata controparte, veicolo, trattamento o causale.
- Nessuna falsa dichiarazione, nessun occultamento di ricavi e nessun dato fiscale inventato.
- Le funzioni fiscali automatizzate devono essere testate su casi reali e aggiornate alle norme applicabili prima di essere considerate definitive.

## Strategia di rilascio

L'automazione viene introdotta per livelli:
1. Riconoscimento automatico di controparti e duplicati.
2. Collegamento automatico di veicoli e documenti correlati.
3. Scelta automatica delle causali e generazione delle scritture.
4. Apprendimento dalle correzioni e dalle scritture approvate.
5. Autocontabilizzazione delle sole regole mature, verificabili e ad alta affidabilità.
6. Riconciliazione automatica di pagamenti, banca, F24 e scadenze.
7. Chiusure e adempimenti fiscali automatizzati dopo copertura completa dei casi normativi.

La completezza contabile non deve essere dichiarata sulla sola base della presenza di una funzione o schermata: servono test automatizzati, controlli di quadratura, casi reali e verifiche fiscali.
