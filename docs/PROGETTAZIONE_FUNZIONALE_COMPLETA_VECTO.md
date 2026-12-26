# VECTO — Progettazione funzionale e architetturale di riferimento

> Versione 1.0 — 26 dicembre 2026  
> Stato: specifica progettuale iniziale, da validare sui punti fiscali/contabili indicati come aperti.  
> Ambito: M&C Auto SNC, con architettura estendibile a più aziende.  
> Questa specifica non certifica la conformità fiscale del software e non sostituisce il professionista incaricato.

## 0. Sintesi esecutiva

VECTO deve diventare un gestionale ERP verticale per il commercio di veicoli usati, con una sola identità del veicolo e domini distinti per operatività, documenti, tesoreria, contabilità, fiscalità e controllo gestionale. La regola architetturale centrale è che **la condivisione di un riferimento non comporta la condivisione automatica degli importi o degli effetti**.

Il prodotto deve acquisire documenti una sola volta, conservarne gli originali, estrarre dati con provenienza, proporre classificazioni e scritture, automatizzare soltanto quando le regole sono esplicite e superate, e portare le eccezioni in una coda di lavoro. Nessuna automazione deve trasformare un dato estratto in un fatto fiscale o contabile definitivo senza i controlli previsti.

La progettazione conferma otto aree operative principali più Configurazione e un Centro attività trasversale. La pubblicazione vetrina resta una funzione operativa collegata al Parco Auto, non un dominio contabile.

### Decisioni architetturali fondamentali

1. **Un solo veicolo**: l'entità `Auto` esistente resta l'identità primaria del veicolo. Non si crea un secondo archivio auto.
2. **Due domini economici non sincronizzati**: controllo gestionale e contabilità ufficiale hanno modelli, API, autorizzazioni e report distinti. Possono condividere ID veicolo e dati identificativi minimi; non importi.
3. **Documento immutabile, interpretazione modificabile e registrazione separata**: originale, estrazione, verifica amministrativa/fiscale e scrittura sono livelli diversi.
4. **La contabilità ufficiale nasce da fatti documentati e regole approvate**: le scritture contabilizzate sono immutabili nella sostanza e si correggono con storni/rettifiche tracciati.
5. **Tesoreria non è contabilità**: fattura, debito/credito, scadenza, pagamento/incasso e movimento bancario sono oggetti distinti, collegabili.
6. **IVA non è una semplice colonna della prima nota**: il dominio IVA ha classificazioni, registri, regole temporali e chiusure proprie, riconciliate con la contabilità.
7. **Regole fiscali versionate per data di efficacia**: in particolare il regime del margine cambia riferimenti normativi dal 1° gennaio 2027.
8. **Modular monolith**: un backend Spring Boot e un database relazionale, con confini di dominio rigorosi e accessi governati da servizi applicativi.
9. **Compatibilità prima delle migrazioni**: non rinominare tabelle esistenti o riscrivere moduli senza una migrazione motivata, una strategia di compatibilità e test sui dati.
10. **Nessun servizio esterno obbligatorio**: Aruba resta il canale esterno di emissione fatture; VECTO acquisisce i documenti senza dipendere dalle sue API.

---

## 1. Audit sintetico dello stato attuale

L'audit è stato condotto sui repository GitHub `gestionale-auto-backend` e `gestionale-auto-frontend`, leggendo il prompt master, gli alberi dei repository e i principali modelli/servizi già presenti. Questa sezione fotografa ciò che è visibile nel codice, non certifica la correttezza fiscale delle implementazioni.

### 1.1 Frontend esistente

La navigazione attuale contiene:
- Panoramica;
- Operatività: Parco Auto e Pubblicazione Vetrina;
- Amministrazione: Documenti e anagrafiche;
- Contabilità: Piano dei conti e prima nota, IVA e regime del margine;
- Analisi: Report.

Le rotte corrispondenti sono già separate per dashboard, inventario, dettaglio movimenti auto, permute, amministrazione, contabilità, IVA, marketing e report. Il problema principale è quindi soprattutto di organizzazione funzionale e di maturità dei flussi, non l'assenza totale di moduli.

### 1.2 Backend esistente

Sono presenti:
- entità `Auto`, `Movimento`, `TransazionePermuta`, `AutoVetrina`;
- documenti e anagrafiche amministrative (`DocumentoAmministrativo`, `AnagraficaAmministrativa`, allegati);
- coda persistente delle importazioni documentali con hash SHA-256, anteprima, stato, storage e riferimento al documento;
- parser/importazione XML e PDF, gestione ZIP e generazione PDF di verifica XML;
- riconoscimento anagrafica;
- causali e proposte contabili da documento;
- prima nota con righe, Dare/Avere, stato, idempotenza, origine, storno e motivazioni;
- piano dei conti, periodi contabili, partitario e bilancio di verifica;
- configurazione IVA, registrazioni IVA e righe, classificazione fiscale veicolo, operazioni del margine, eventi, prospetto/chiusura del margine globale, liquidazioni periodiche e F24;
- calcoli economici dei veicoli e report.

### 1.3 Rischi e debiti architetturali da affrontare

| Area | Evidenza attuale | Conseguenza progettuale |
|---|---|---|
| Movimenti veicolo | `movimenti_veicolo` contiene costo/ricavo, categoria, data e importo; `EconomiaService` li usa per margini, capitale immobilizzato e vendita | Trattarli come movimenti gestionali/operativi storici, non come scritture contabili o pagamenti. Valutare una migrazione semantica graduale senza perdere dati. |
| Vendita veicolo | `EconomiaService.vendi` registra costo acquisto mancante, spese e ricavo vendita creando `Movimento` | Il completamento commerciale non deve creare implicitamente una registrazione contabile ufficiale. Separare evento vendita, dato gestionale e documento/contabilizzazione. |
| Documenti | `admin_documenti` contiene dati principali e JSON `dati_estratti`; `importazioni_documentali` conserva la coda e il file temporaneo | Mantenere compatibilità con tabelle esistenti; introdurre un livello tipizzato/versionato per estrazioni, verifiche e relazioni, evitando di affidare tutto a un JSON opaco. |
| Anagrafiche | `admin_anagrafiche` ha ruolo cliente/fornitore/entrambi | Evolvere verso anagrafica condivisa con identificativi fiscali normalizzati e ruoli multipli; evitare duplicati e non forzare cliente/fornitore come entità separate. |
| IVA | Esistono configurazione, metodo margine, regime veicolo, operazioni e chiusure | Non duplicare il motore; verificare copertura normativa, metodo applicabile, gestione casi speciali, versionamento, quadrature e collegamento con registrazioni ufficiali. |
| Prima nota | Bozze, causali, contabilizzazione e storni già modellati | Riutilizzare; completare audit append-only, periodi, numerazioni, controlli, collegamenti partite/IVA e chiusure. |
| Prefisso tabelle | Esistono tabelle `admin_*` già in uso | Non rinominarle ora. Per nuove tabelle usare nomi italiani coerenti senza prefisso `admin_`. |
| Confini domini | Servizi economici e movimenti sono nel package applicativo generale | Introdurre confini applicativi e policy di scrittura per evitare dipendenze trasversali incontrollate. |
| Multi-azienda | Configurazione IVA descritta come singleton; modelli non uniformemente tenant-aware | Non dichiarare multi-azienda pronta. Progettare `azienda_id` e isolamento prima di commercializzare a più imprese. |
| Storage | La coda conserva originale nello storage configurato e lo rimuove dopo conferma | Definire conservazione documentale a lungo termine: il file originale deve restare associato al documento definitivo, non scomparire quando la coda viene confermata. Verificare anche backup, retention e accesso. |

### 1.4 Conservazione dell'originale: stato verificato nel codice

Il flusso di conferma della coda non elimina l'unica copia del documento. `CodaImportazioniService.conferma` rilegge il file temporaneo e invoca `ImportazioneAutomaticaService.conferma(file, request)`; il percorso passa a `ImportazioneDocumentoService.conferma(file, request)` e quindi a `AmministrazioneService.creaDocumentoImportato(..., file)`, che crea un record `AllegatoAmministrativo` e salva una copia definitiva nello storage collegata al documento. Solo dopo, il file temporaneo della coda viene eliminato.

La conservazione è quindi **implementata nel percorso ordinario** e la precedente formulazione che descriveva la cancellazione dell'originale come perdita documentale era troppo forte. Restano da verificare e rafforzare:
- atomicità tra transazione DB e operazioni sullo storage esterno;
- gestione degli oggetti orfani se il commit DB fallisce dopo l'upload;
- gestione degli allegati mancanti o non raggiungibili;
- verifica periodica di hash, dimensione e integrità del contenuto;
- retention, backup, ripristino e portabilità dello storage.

L'upload su storage e il commit del database non costituiscono un'unica transazione distribuita. È quindi raccomandato un processo di riconciliazione/outbox o un job di controllo degli oggetti, prima di considerare la conservazione documentale robusta per uso professionale.

### 1.5 Punto critico: classificazione della parte economica

La tabella `movimenti_veicolo` non contiene attualmente una tipizzazione sufficiente per distinguere:
- budget/stima;
- consuntivo gestionale;
- costo documentato ma non contabilizzato;
- fattura contabilizzata;
- pagamento;
- ricavo commerciale;
- ricavo fiscalmente rilevato.

Non si deve tentare di risolvere la distinzione con un semplice flag. Occorre separare i domini e migrare/riclassificare i dati storici con una regola esplicita, mantenendo la provenienza e senza attribuire loro retroattivamente valenza contabile.

---

## 2. Visione di prodotto, utenti e principi

### 2.1 Obiettivo

VECTO è un ERP verticale per operatori che acquistano, preparano e rivendono veicoli usati. Deve coprire il flusso dalla trattativa al risultato economico e alla corretta gestione amministrativa, finanziaria, contabile e fiscale.

Il sistema deve ridurre la ripetizione dei dati: un documento o un evento aziendale viene registrato una volta e può generare più effetti indipendenti, ciascuno nel proprio dominio. Esempio: una fattura di acquisto può alimentare il fascicolo del veicolo, il debito verso il fornitore, una proposta contabile e una proposta IVA; nessuno di questi effetti deve essere considerato automaticamente confermato solo perché è stato creato il documento.

### 2.2 Ruoli applicativi

- **Titolare / amministratore aziendale**: visione completa, configurazione, approvazioni, chiusure e autorizzazioni.
- **Operatore commerciale**: lead, trattative, acquisti/vendite, veicoli, consegne e documenti operativi; nessuna modifica alle scritture contabilizzate.
- **Amministrazione**: documenti, anagrafiche, scadenze, partite e pratiche; propone classificazioni.
- **Tesoreria**: incassi, pagamenti, movimenti finanziari e riconciliazioni; non modifica le causali contabili.
- **Contabile**: piano dei conti, prima nota, mastri, partitario, periodi, quadrature e scritture.
- **Responsabile fiscale**: classificazioni IVA, registro, regime del margine, liquidazioni e verifiche.
- **Controller**: budget, previsioni, scenari, indicatori gestionali.
- **Consulente esterno / revisore**: accesso limitato in lettura o esportazione, ove autorizzato.

I ruoli sono profili di permesso, non necessariamente persone diverse. Per M&C Auto possono essere inizialmente assegnati a un numero ristretto di utenti, ma le autorizzazioni devono essere già separabili.

### 2.3 Principi UX

- Le schermate devono seguire l'attività da svolgere, non le tabelle.
- Ogni record ha una pagina di dettaglio canonica; le viste in altri moduli sono collegamenti o proiezioni.
- Le liste devono offrire filtri, stato, ricerca, ordinamento, azioni contestuali e link al dettaglio.
- Le azioni con effetti irreversibili richiedono conferma, motivazione ove necessaria e riepilogo degli effetti.
- Gli stati devono essere leggibili e distinti da semplici etichette descrittive.
- Le schermate devono evidenziare fonte, data di aggiornamento e livello di verifica di importi e classificazioni.
- Il sistema deve spiegare perché una proposta è stata generata o bloccata.
- Evitare dashboard che sommano valori di domini diversi senza dichiararlo.

---

## 3. Mappa dei processi aziendali end-to-end

### 3.1 Acquisto di un veicolo

**Sequenza di riferimento**
1. Creazione lead/opportunità di acquisto o trattativa.
2. Raccolta dati del venditore e verifica anagrafica.
3. Valutazione e proposta economica interna (dato gestionale).
4. Accettazione dell'accordo e raccolta del contratto/atto.
5. Identificazione univoca del veicolo (targa, telaio, dati tecnici).
6. Registrazione dell'acquisizione nel Parco Auto, con stato coerente.
7. Acquisizione del documento fiscale o dell'atto, se previsto.
8. Verifica della provenienza e del trattamento IVA applicabile.
9. Creazione della partita/debito quando ne ricorrono i presupposti.
10. Proposta contabile e IVA, ognuna indipendente e verificabile.
11. Registrazione di caparra/acconto/saldo come evento finanziario distinto.
12. Riconciliazione del pagamento con la partita e il movimento bancario/cassa.
13. Registrazione dei costi successivi, collegati al veicolo e al documento.
14. Preparazione, pubblicazione e disponibilità alla vendita.

**Controlli**
- targa e telaio duplicati o già associati;
- identità del venditore e identificativi fiscali;
- coerenza tra soggetto, documento, importo e veicolo;
- titolarità/documenti del veicolo e stato della pratica;
- provenienza fiscale e ammissibilità al regime;
- presenza di un documento che supporti il fatto;
- duplicati binari e semantici;
- periodo contabile aperto e regole IVA applicabili.

**Eccezioni**
- acquisto da privato senza fattura: il documento di supporto è l'atto/contratto o altra documentazione prevista; non si genera una fattura fittizia;
- acquisto da operatore con regime IVA diverso: classificazione non automatica se i requisiti non sono chiari;
- acquisto intracomunitario/estero: blocco per verifica specialistica finché il trattamento non è configurato;
- permuta: creare due posizioni veicolo e una transazione collegata, senza ridurre l'operazione a un unico movimento;
- annullamento: annullare la trattativa o generare gli effetti correttivi pertinenti, senza cancellare documenti già rilevanti.

### 3.2 Vendita di un veicolo

**Sequenza di riferimento**
1. Lead cliente e trattativa.
2. Prezzo richiesto, prezzo obiettivo e sconti in dominio gestionale/commerciale.
3. Prenotazione, caparra o acconto con documento e movimento finanziario appropriato.
4. Verifica del veicolo, disponibilità e documenti.
5. Contratto e accordi.
6. Gestione permuta, se presente.
7. Consegna e passaggio di proprietà, con date e prove documentali.
8. Emissione della fattura tramite Aruba o altro canale esterno dell'azienda.
9. Acquisizione in VECTO della fattura emessa e collegamento alla vendita/veicolo.
10. Classificazione IVA e regime del margine.
11. Rilevazione del credito e scadenza, se non incassato contestualmente.
12. Incasso totale/parziale, riconciliazione e chiusura partita.
13. Scrittura contabile, con competenza e momento IVA determinati secondo regole applicabili.
14. Chiusura del ciclo commerciale e aggiornamento dello stato veicolo.

**Controlli**
- veicolo vendibile e non già venduto;
- cliente identificato;
- coerenza contratto, consegna e fattura;
- data di effettuazione IVA distinta dalla data documento e dalla data incasso;
- regime fiscale del veicolo già verificato;
- corretta annotazione del regime in fattura;
- nessuna contabilizzazione duplicata;
- permuta valorizzata e collegata alle due operazioni.

### 3.3 Costi e interventi sul veicolo

Ogni costo deve avere:
- soggetto/fornitore;
- documento o motivazione documentale;
- data documento e data competenza/operazione ove rilevanti;
- importo e trattamento IVA;
- veicolo associato, se specifico;
- natura: riparazione, accessorio, trasporto, preparazione, garanzia, commissione, altro;
- dominio di destinazione (gestionale, contabile, IVA, tesoreria) esplicito.

La stessa fattura può essere ripartita tra più veicoli o categorie. La ripartizione deve sommare al totale e conservare il collegamento al documento originale. Il costo gestionale per veicolo può avere una diversa allocazione o stima, ma non deve sovrascrivere quella contabile/fiscale.

### 3.4 Tesoreria e riconciliazione

1. Importazione o inserimento di estratti/movimenti bancari e cassa.
2. Normalizzazione di data, segno, importo, valuta, causale e controparte.
3. Matching automatico con partite aperte, con punteggio e motivazione.
4. Proposta di abbinamento per pagamenti parziali, multipli o cumulativi.
5. Verifica delle differenze, commissioni, insoluti e rimborsi.
6. Conferma dell'abbinamento.
7. Aggiornamento dello stato della partita e del saldo del conto finanziario.
8. Produzione dell'eventuale effetto contabile previsto dalla regola, senza creare un secondo movimento di cassa.

Un pagamento non crea un costo se il costo è già rilevato dalla fattura. Un incasso non crea un ricavo se il ricavo è già rilevato. Le scritture finanziarie devono chiudere/aggiornare partite e conti finanziari, non duplicare il documento economico.

### 3.5 Chiusura contabile e fiscale

- bloccare nuovi inserimenti nel periodo chiuso, salvo processi correttivi autorizzati;
- completare documenti e classificazioni mancanti;
- verificare partite aperte e movimenti non riconciliati;
- verificare registri IVA e liquidazioni;
- controllare quadratura Dare/Avere, mastri, partitario e bilancio di verifica;
- eseguire scritture di assestamento documentate;
- controllare rimanenze e valorizzazione dei veicoli;
- produrre prospetti e pacchetto di revisione;
- confermare la chiusura con snapshot, utente, data, versione delle regole e hash dei dati rilevanti;
- rettificare periodi chiusi con scritture nel periodo consentito e riferimenti all'origine, non riscrivendo il passato.

---

## 4. Architettura informativa e navigazione proposta

La struttura proposta è confermata, con una distinzione esplicita tra processi commerciali e inventario.

### 4.1 Menu principale

1. **Panoramica**
2. **Vendite e acquisti**
3. **Parco Auto**
4. **Amministrazione**
5. **Tesoreria**
6. **Contabilità**
7. **Fiscale e IVA**
8. **Controllo di gestione**
9. **Configurazione**

Il **Centro attività e anomalie** è un elemento trasversale (icona/contatore globale e pagina dedicata), non una decima area di dominio.

### 4.2 Panoramica

**Scopo:** indicare cosa richiede attenzione e dare una sintesi affidabile.

Widget:
- veicoli per stato e giorni di giacenza;
- trattative da seguire e consegne prossime;
- documenti in coda, da verificare o con errori;
- proposte contabili da controllare;
- registrazioni IVA da classificare;
- partite scadute e scadenze prossime;
- movimenti finanziari non abbinati;
- periodi contabili/fiscali da chiudere;
- liquidità e previsione a breve;
- KPI gestionali, separati da saldi e risultati contabili.

Ogni widget indica fonte e dominio. Non consentire modifiche dirette a valori aggregati: l'azione apre il record nel modulo proprietario.

### 4.3 Vendite e acquisti

Sottosezioni:
- Opportunità e trattative;
- Acquisti veicoli;
- Vendite veicoli;
- Permute;
- Contratti, prenotazioni e consegne;
- Storico operazioni.

È il modulo che governa la relazione commerciale e il processo giuridico-operativo. Non sostituisce il Parco Auto, la gestione documentale o la contabilità.

### 4.4 Parco Auto

Sottosezioni:
- Inventario;
- Disponibili / in preparazione / prenotate / vendute / archiviate;
- Dettaglio veicolo;
- Documenti e pratiche del veicolo;
- Costi e interventi;
- Pubblicazione vetrina.

La pubblicazione vetrina resta accessibile qui e mantiene le funzioni esistenti di foto, descrizione, prezzo e pubblicazione. Non deve essere confusa con una vendita conclusa.

### 4.5 Amministrazione

Sottosezioni:
- Centro documenti e importazioni;
- Documenti ricevuti;
- Documenti emessi/importati;
- Anagrafiche;
- Ciclo passivo;
- Ciclo attivo;
- Scadenziario amministrativo;
- Pratiche e fascicoli.

Il Centro documenti è il punto di ingresso e archivio; ciclo passivo/attivo sono viste di processo sui documenti e sulle partite, non archivi duplicati. L'emissione fatture rimane su Aruba, senza API obbligatorie.

### 4.6 Tesoreria

Sottosezioni:
- Situazione finanziaria;
- Conti bancari e cassa;
- Incassi;
- Pagamenti;
- Partite aperte;
- Scadenzario;
- Movimenti finanziari;
- Riconciliazione;
- Previsione liquidità.

Non collocare qui costi/ricavi gestionali o scritture di prima nota. La tesoreria gestisce disponibilità, flussi, partite e abbinamenti.

### 4.7 Contabilità

Sottosezioni:
- Prima nota;
- Proposte da documenti;
- Scritture da contabilizzare;
- Piano dei conti;
- Causali;
- Mastri;
- Partitario;
- Libro giornale;
- Bilancio di verifica;
- Assestamenti e rettifiche;
- Cespiti/ammortamenti;
- Rimanenze e chiusura esercizio;
- Periodi contabili e audit.

La prima nota è la registrazione contabile. Non deve diventare un contenitore di movimenti bancari non riconciliati o di importi di controllo gestionale.

### 4.8 Fiscale e IVA

Sottosezioni:
- Profilo fiscale aziendale;
- Classificazione IVA documenti;
- Classificazione fiscale veicoli;
- Registro IVA;
- Registro del margine;
- Prospetti e liquidazioni;
- Crediti/debiti IVA;
- F24;
- Controlli e quadrature;
- Esportazioni e fascicolo fiscale.

La configurazione del metodo del margine deve essere esplicita, versionata e supportata da evidenza della scelta aziendale. Il sistema non deve dedurre la scelta dal comportamento passato o da una descrizione informale.

### 4.9 Controllo di gestione

Sottosezioni:
- Quaderno gestionale;
- Redditività per veicolo;
- Conto economico gestionale;
- Costi generali;
- Budget;
- Forecast;
- Scenari;
- Rotazione e giacenza;
- Capitale immobilizzato gestionale;
- Confronti informativi con contabilità.

Ogni report mostra chiaramente “GESTIONALE” oppure “CONTABILE/FISCALE”. Nessuna scrittura contabile o IVA può essere generata da questa sezione.

### 4.10 Configurazione

Sottosezioni:
- Azienda e sedi;
- Utenti, ruoli e permessi;
- Piano dei conti;
- Causali e regole contabili;
- Regole di riconoscimento documenti/anagrafiche/veicoli;
- Parametri IVA e decorrenze;
- Metodo e periodicità del margine;
- Conti finanziari;
- Numerazioni e protocolli;
- Categorie gestionali;
- Audit e log;
- Backup, retention e conservazione.

---

## 5. Scheda veicolo: modello di esperienza

La scheda veicolo è la pagina canonica per l'identità dell'auto e aggrega sezioni separate.

### Testata persistente
- marca/modello/versione;
- targa e telaio (VIN);
- stato del ciclo di vita;
- data acquisizione e data vendita/consegna;
- alert documentali e pratiche;
- link alla trattativa di acquisto e alla vendita;
- stato pubblicazione.

### Tab 1 — Panoramica operativa
Timeline di eventi, stato, ubicazione, preparazione, appuntamenti, pubblicazione e consegna.

### Tab 2 — Dati e documenti
Documenti originali, atti, fatture, contratti, documenti del veicolo, estrazioni e verifiche. Ogni dato estratto mostra il campo originale e la fonte.

### Tab 3 — Gestione interna
Valori modificabili: prezzo obiettivo, valutazione, costi stimati, budget, forecast, note e scenari. Ogni riga è etichettata come stima, budget, previsione o consuntivo gestionale. Non crea partite o scritture.

### Tab 4 — Amministrativo
Controparti, documenti collegati, stato di verifica, scadenze e pratiche.

### Tab 5 — Fiscale
Provenienza acquisto, regime applicabile, metodo, evidenze, stato di verifica, operazioni del margine e riferimenti normativi efficaci alla data. I campi fiscali sono modificabili solo da ruoli autorizzati e con audit.

### Tab 6 — Contabile
Scritture contabilizzate collegate, conti movimentati, riferimenti alle righe e partite. La scheda non permette di modificare direttamente una scrittura contabilizzata.

### Tab 7 — Vetrina
Annuncio, immagini, prezzo pubblicato, stato pubblicazione e collegamento alla pagina pubblica.

### Tab 8 — Confronto
Confronto informativo tra prezzo/costi/margine gestionali, valori documentali, scritture e dati fiscali. Ogni colonna espone definizione, fonte, data e stato. Nessuna funzione “sincronizza” o “allinea importi”.

---

## 6. Modello concettuale dei dati

Il modello seguente è una proposta logica. Non autorizza a creare immediatamente tutte le tabelle: prima occorre mappare le entità esistenti, le FK, i dati reali e le API. Le nuove entità devono riutilizzare i modelli già presenti dove corretti.

### 6.1 Azienda e anagrafiche

- `Azienda`: ragione sociale, identificativi fiscali, sede, regime contabile/fiscale, esercizi e parametri. Ogni dominio aziendale deve essere isolabile per azienda, anche se inizialmente esiste una sola azienda.
- `Anagrafica`: soggetto fisico/giuridico, denominazione, P.IVA, CF, indirizzi, PEC, SDI, coordinate e contatti.
- `RuoloAnagrafica`: cliente, fornitore, intermediario, banca, professionista, altro; un soggetto può avere più ruoli.
- `IdentificativoAnagrafica`: identificativi normalizzati e verificati con fonte e validità.

Riutilizzare `AnagraficaAmministrativa` e tabella `admin_anagrafiche`; valutare estensione graduale, non duplicazione.

### 6.2 Veicoli e processi commerciali

- `Auto`: identità veicolo esistente, con unicità VIN se disponibile e normalizzazione targa.
- `Trattativa`: opportunità, controparte, fase, responsabile, date, valore proposto, motivi e storico.
- `OperazioneAcquisto` / `OperazioneVendita`: processo commerciale e giuridico, riferimenti a veicolo, controparte, contratto, consegna e documenti.
- `TransazionePermuta`: transazione esistente da mantenere, con riferimenti ai due veicoli e ai valori documentali/contrattuali distinti.
- `EventoVeicolo`: timeline append-only di cambi di stato, consegna, preparazione e pubblicazione.

### 6.3 Documenti

- `DocumentoAmministrativo`: record principale già esistente; tipo, direzione, numero, date, controparte, importi riepilogativi, stato e azienda.
- `AllegatoDocumento`: file originale, MIME, dimensione, SHA-256, storage key, nome originale, data acquisizione, versione e retention. L'originale non viene sovrascritto.
- `EstrazioneDocumento`: versione parser, schema, payload tipizzato, campi estratti, confidenza, errori e riferimenti alle pagine/elementi.
- `RigaDocumento`: righe articolo/servizio e riepiloghi IVA, con importi e descrizioni esattamente estratti.
- `VerificaDocumento`: esito formale/sostanziale, utente, data, motivazione e snapshot prima/dopo.
- `CollegamentoDocumento`: relazione N:M tra documento e veicolo/trattativa/operazione/partita/registrazione.
- `IdentitàDocumento`: chiave semantica e regole per duplicati, rettifiche e documenti correlati.

Riutilizzare `ImportazioneDocumentale` come coda di lavorazione, non come archivio definitivo. La coda deve riferirsi al documento e al file definitivo conservato.

### 6.4 Contabilità

- `ContoContabile`, `CausaleContabile`, `RigaCausaleContabile`: modelli esistenti da evolvere e versionare.
- `PrimaNota`, `RigaPrimaNota`: modelli esistenti; una registrazione contabilizzata non viene modificata, ma stornata/rettificata.
- `PeriodoContabile`, `EventoPeriodoContabile`: modelli esistenti, con chiusura e riapertura governate.
- `Partitario`: vista/ledger delle partite clienti e fornitori, con scadenze e pagamenti collegati.
- `ScritturaOrigine`: legame esplicito tra scrittura e fonte (documento, assestamento, incasso/pagamento, apertura).
- `AuditContabile`: eventi append-only e snapshot di modifiche/azioni.

Ogni scrittura deve avere data registrazione, data documento quando pertinente, descrizione, origine, righe Dare/Avere, valuta, periodo, autore, timestamp, causale/versione, fonte e stato.

### 6.5 IVA e fiscalità

Riutilizzare:
- `ConfigurazioneIva`;
- `RegimeIvaVeicolo`;
- `RegistrazioneIva` e righe;
- `OperazioneMargineIva` ed eventi;
- `LiquidazioneMargineGlobale`;
- `LiquidazionePeriodicaIva`;
- `MovimentoF24`.

Completare con:
- regole fiscali versionate per data efficacia;
- evidenza documentale della scelta del metodo;
- registri e snapshot chiusi;
- collegamenti tra righe IVA, documenti, veicoli e scritture;
- gestione separata dei casi non coperti dal motore standard;
- esiti di quadratura e controlli di periodo.

### 6.6 Tesoreria

Nuove entità da valutare:
- `ContoFinanziario`: banca/cassa, IBAN mascherato, valuta e stato.
- `MovimentoFinanziario`: importo, segno, data valuta/contabile, causale, controparte, fonte e stato.
- `Partita`: credito/debito originato da documento o altro titolo.
- `ScadenzaPartita`: scadenze rateali, importo e stato.
- `AllocazionePagamento`: abbinamento parziale/totale tra movimento e partita.
- `Riconciliazione`: sessione, statement, regole, esiti e differenze.

Un movimento finanziario non è una fattura e non è una scrittura contabile completa; la contabilizzazione dell'incasso/pagamento è un effetto distinto e collegato.

### 6.7 Controllo gestionale

Nuove entità:
- `VoceGestionale`: importo, segno, categoria, data, descrizione, stato gestionale e veicolo opzionale.
- `ScenarioGestionale`: scenario base/alternativo e periodo.
- `Budget` / `BudgetRiga`: valori previsti per periodo/categoria/veicolo.
- `Forecast` / `ForecastRiga`: previsione aggiornata e versione.
- `NotaGestionale`: annotazioni e valutazioni.

Ogni dato gestionale deve essere marcato come stima, budget, forecast, scenario o consuntivo gestionale. Le API di questo dominio non devono chiamare servizi contabili/IVA/tesoreria in scrittura.

### 6.8 Vincoli tecnici

- Importi con `DECIMAL`/BigDecimal, mai floating point per calcoli finanziari.
- Date e timestamp distinti; memorizzazione coerente e visualizzazione Europe/Rome.
- Valuta esplicita.
- Chiavi esterne e vincoli univoci per idempotenza.
- Versione delle regole applicate.
- Soft delete solo dove sensato; per documenti e scritture usare stati/annullamenti tracciati.
- Audit di autore e timestamp per ogni operazione rilevante.
- Nessuna cancellazione fisica di registrazioni contabilizzate.
- Nessun campo importo condiviso tra gestione interna e contabilità ufficiale.

---

## 7. Matrice degli effetti tra domini

| Evento / fonte | Parco Auto | Amministrazione | Tesoreria | Contabilità | IVA/Fiscale | Controllo gestione |
|---|---|---|---|---|---|---|
| Trattativa acquisto | Stato/identità in preparazione | Anagrafica e documenti | Nessun effetto, salvo caparra reale documentata | Nessun effetto automatico | Nessun effetto definitivo | Budget/valutazione |
| Atto acquisto | Collegamento veicolo | Documento originale e verifica | Eventuale partita secondo titolo | Bozza secondo regole | Classificazione provenienza da verificare | Valore stimato/consuntivo gestionale separato |
| Fattura acquisto | Collegamento al veicolo | Documento e righe | Debito/scadenza proposta | Bozza contabile | Bozza IVA/classificazione | Può essere confrontata, mai sincronizzata |
| Costo preparazione | Evento/intervento | Documento e controparte | Debito/pagamento | Scrittura secondo competenza | Trattamento IVA specifico | Costo gestionale separato |
| Vendita/contratto | Stato prenotato/venduto secondo eventi | Contratto e documenti | Caparra/acconto, se presenti | Nessun effetto dal solo preventivo | Nessun effetto dal solo preventivo | Prezzo atteso/scenario |
| Consegna | Evento e stato | Evidenza documentale | Nessun effetto automatico | Valutare competenza | Data IVA da regola normativa | Consuntivo operativo |
| Fattura vendita | Collegamento alla vendita | Documento emesso importato | Credito/scadenza | Bozza contabile | Classificazione e registro | Confronto informativo |
| Incasso/pagamento | Nessun cambio costo/ricavo | Riferimento al documento | Movimento e allocazione | Scrittura finanziaria collegata | Nessuna modifica automatica del trattamento originario salvo regole specifiche | Flusso di cassa gestionale se esplicitamente registrato |
| Budget/forecast | Nessuno stato fiscale/contabile | Nessun documento | Nessun movimento reale | Nessuna scrittura | Nessun registro | Aggiorna solo report gestionali |
| Storno contabile | Nessun effetto automatico | Fonte collegata | Nessun effetto salvo partita/tesoreria | Scrittura inversa tracciata | Valutare rettifica IVA separata | Non riscrive retroattivamente i dati gestionali |

---

## 8. Automazione e Centro attività

### 8.1 Stati standard

- **AUTOMATICO**: tutte le condizioni sono verificate, la regola è attiva e la scrittura è autorizzata.
- **DA_CONFERMARE**: proposta completa ma richiede una decisione umana.
- **DA_VERIFICARE**: dati mancanti, ambigui o incoerenti.
- **BLOCCATO**: duplicato, periodo chiuso, conflitto o violazione di vincolo.
- **COMPLETATO**: effetto eseguito e tracciato.
- **ERRORE_RIPROCESSABILE**: errore tecnico transitorio con retry sicuro.
- **ERRORE_NON_RIPROCESSABILE**: input non valido o regola non applicabile.

### 8.2 Matrice iniziale

| Processo | Automatico | Con verifica | Bloccato |
|---|---|---|---|
| Import XML valido | Hash, parsing, estrazione e direzione certa | Anagrafica/veicolo con match ambiguo | File non valido, firma/hash conflittuale |
| PDF | Archiviazione e metadati | OCR/lettura e classificazione | Documento illeggibile o non supportato |
| Riconoscimento controparte | P.IVA/CF esatti e univoci | Denominazione simile | Identificativi conflittuali |
| Riconoscimento veicolo | VIN esatto | Targa senza VIN o più match | VIN/targa in conflitto |
| Proposta contabile | Causale univoca e controlli superati | Regola generica o documento non standard | Scrittura sbilanciata/periodo chiuso |
| Autocontabilizzazione | Regola approvata, fonte verificata, periodo aperto, nessuna anomalia | Eccezione o confidenza non sufficiente | Duplicato o violazione contabile |
| Proposta IVA | Dati strutturati e trattamento già classificato | Regime speciale o provenienza da confermare | Dati incompatibili o metodo non attivo |
| Matching pagamenti | Riferimento univoco/importo/data coerenti | Più partite o importo parziale | Conto/valuta/controparte incoerenti |
| Chiusura periodo | Quadrature tutte superate | Differenze motivate e autorizzate | Partite/registrazioni mancanti o periodo non sequenziale |

### 8.3 Requisiti di affidabilità

- Idempotency key stabile per ogni comando che crea effetti.
- Lock e vincoli DB per prevenire concorrenza.
- Retry solo per errori transitori e senza duplicare effetti.
- Outbox o pattern equivalente per operazioni DB + storage.
- Correlation ID per seguire un documento tra moduli.
- Audit di input, regola selezionata, versione, output e motivazione.
- Possibilità di riprocessare una fase senza ripetere quelle già completate.
- Nessuna automazione fiscale definitiva basata solo su OCR o matching testuale.

### 8.4 Centro attività

Unifica:
- documenti da verificare;
- importazioni fallite;
- anagrafiche da associare;
- veicoli da identificare;
- proposte contabili;
- classificazioni IVA;
- partite scadute;
- movimenti bancari non riconciliati;
- periodi da chiudere;
- anomalie di quadratura.

Ogni attività deve avere proprietario, priorità, scadenza, stato, origine, motivazione e link all'oggetto canonico. Il Centro attività non deve possedere i dati economici: orchestra il lavoro sui moduli proprietari.

---

## 9. Specifiche dei report e KPI

### 9.1 Report operativi

- Veicoli per stato, giorni in stock e fase preparazione.
- Trattative aperte, tasso conversione, tempo medio acquisto-vendita.
- Veicoli senza documenti obbligatori o classificazione.
- Pubblicazioni attive e annunci da aggiornare.

Fonte: processi commerciali e Parco Auto. Non rappresentano risultati contabili.

### 9.2 Report gestionali

- Margine gestionale per veicolo = ricavi gestionali attribuiti meno costi gestionali attribuiti, secondo regole configurate.
- Margine atteso = prezzo obiettivo/forecast meno costi previsti.
- Rotazione = giorni tra acquisizione e vendita; indicare gestione dei veicoli ancora in stock.
- Capitale immobilizzato gestionale = valore gestionale assegnato ai veicoli in stock, non automaticamente valore civilistico di bilancio.
- Budget vs consuntivo gestionale per categoria e periodo.
- Forecast di ricavi, costi e cassa.

Ogni report dichiara che i valori sono gestionali e non equivalgono a imponibile IVA, margine fiscale o utile di bilancio.

### 9.3 Report tesoreria

- Saldi per conto finanziario.
- Scadenze attive/passive per periodo.
- Incassi e pagamenti pianificati/effettuati.
- Partite scadute.
- Movimenti non riconciliati.
- Previsione liquidità a 7/30/90 giorni.

Fonte: conti finanziari, partite, scadenze e allocazioni. I valori previsionali sono distinti dai saldi effettivi.

### 9.4 Report contabili

- Libro giornale.
- Mastri e partitario.
- Bilancio di verifica.
- Saldi patrimoniali ed economici.
- Scritture in bozza, contabilizzate, stornate.
- Quadratura Dare/Avere.
- Scritture senza fonte o documenti senza scrittura, quando attesa.

Il bilancio deve essere prodotto esclusivamente dalle scritture contabilizzate e dagli assestamenti pertinenti, secondo piano dei conti e principi applicabili. La presentazione civilistica deve rispettare il quadro normativo e i principi contabili pertinenti; OIC 12 disciplina struttura e contenuto degli schemi per le società che redigono il bilancio secondo il codice civile.

### 9.5 Report fiscali

- Registro IVA acquisti/vendite;
- liquidazioni periodiche e relativi dettagli;
- registro del margine e prospetti per periodo;
- riconciliazione tra registri IVA, documenti e scritture;
- F24 e scadenze;
- anomalie fiscali e documenti non classificati.

Ogni report deve dichiarare se è una vista di lavoro, un prospetto di simulazione, una bozza o un risultato confermato. Non chiamare “liquidazione ufficiale” un prospetto non validato secondo le regole applicabili.

### 9.6 Quadrature minime

1. Dare = Avere per ogni scrittura e periodo.
2. Somma saldi mastri = bilancio di verifica.
3. Partitario clienti/fornitori riconciliato con conti di controllo.
4. Partite aperte riconciliate con saldi crediti/debiti.
5. Movimenti finanziari riconciliati con saldi conti.
6. Registrazioni IVA riconciliate con documenti e scritture pertinenti.
7. Registro margine riconciliato con documenti, veicoli e metodo applicato.
8. Rimanenze veicoli riconciliate con inventario fisico e valutazione contabile.
9. Documenti originali sempre raggiungibili dai processi che li hanno utilizzati.
10. Ogni differenza deve avere stato, importo, fonte e motivazione.

---

## 10. Specifiche contabili e fiscali: vincoli di progetto

### 10.1 Contabilità generale

La contabilità deve applicare la partita doppia, piano dei conti coerente con la forma giuridica e le esigenze aziendali, competenza economica, prudenza e gli altri principi applicabili. Il sistema deve distinguere:
- data documento;
- data effettuazione operazione;
- data registrazione;
- data esigibilità IVA;
- data scadenza;
- data pagamento/incasso;
- periodo contabile e periodo IVA.

Non assumere che coincidano.

Le scritture contabili contabilizzate sono immodificabili nella sostanza. La correzione è effettuata con storno/rettifica collegati e motivati. Il sistema deve conservare autore, data, versione della causale e documento sorgente.

### 10.2 Regime del margine: gestione delle decorrenze normative

Il sistema deve versionare le regole per data dell'operazione e non sovrascrivere i riferimenti storici.

- **Fino al 31 dicembre 2026**: riferimenti al D.L. 41/1995, in particolare art. 36 per la base imponibile e art. 38 per fatturazione/registrazione, oltre alle disposizioni applicabili.
- **Dal 1° gennaio 2027**: entra in applicazione il Testo unico IVA, D.Lgs. 19 gennaio 2026 n. 10. Il regime dei beni usati è ricollocato principalmente negli artt. 143 (base imponibile), 144 (operazioni con l'estero e volume d'affari) e 145 (fatturazione e registrazione), secondo la decorrenza prevista dall'art. 171.
- L'art. 143, comma 6, disciplina la determinazione globale per il commercio di veicoli usati, salva l'opzione per la determinazione secondo il comma 1, con le modalità previste. Perciò il modello deve gestire sia metodo globale sia metodo analitico e registrare la prova dell'eventuale opzione, la decorrenza e le modalità di comunicazione. La scelta effettiva di M&C Auto deve essere confermata documentalmente dal professionista, soprattutto per il passaggio 2026/2027.
- L'art. 145 disciplina l'annotazione nel registro speciale per il metodo analitico e la fatturazione senza esposizione separata dell'imposta quando ricorrono i presupposti del regime.

**Decisione di prodotto:** non fissare il metodo su tutte le operazioni né attivare calcoli definitivi senza una configurazione aziendale confermata, una data di efficacia e l'evidenza della scelta. Non presumere che una configurazione storica “globale” costituisca da sola prova dell'opzione o della corretta applicazione.

### 10.3 Classificazione per singolo veicolo

Per ogni veicolo registrare:
- provenienza e soggetto cedente;
- natura dell'acquisto e documento;
- trattamento fiscale proposto e confermato;
- regime e metodo applicabile;
- data di efficacia;
- evidenza documentale e motivazione;
- responsabile e data validazione;
- eventuali eventi successivi che modificano la posizione.

La classificazione aziendale non sostituisce la verifica della singola operazione. Un veicolo non classificato resta escluso da calcoli fiscali definitivi.

### 10.4 Regole da non implementare senza validazione professionale

- trattamento IVA di permute e conguagli;
- acquisti da soggetti UE/extra-UE e veicoli già assoggettati a regime del margine in altro Stato;
- beni acquistati con IVA detraibile e successiva rivendita;
- riparazioni e spese accessorie rilevanti nel metodo applicato;
- operazioni con aliquote diverse e ripartizione del margine;
- cessioni non imponibili/esportazioni e relative esclusioni dal calcolo;
- note di credito/debito, resi e annullamenti;
- rimanenze e valutazione civilistica dei veicoli;
- competenza, caparre, acconti e data di effettuazione;
- registri obbligatori e conservazione.

Le regole vanno implementate come casistiche esplicite, con test e riferimenti normativi, non con formule generiche o inferenze da testo libero.

---

## 11. Sicurezza, audit, qualità e requisiti non funzionali

### 11.1 Sicurezza

- autenticazione e autorizzazione lato backend, non solo UI;
- permessi per dominio e per azione;
- segregazione azienda/tenant prevista nel modello;
- cifratura in transito e protezione degli oggetti documentali;
- URL storage non pubblici per documenti fiscali;
- accesso ai documenti tracciato;
- protezione upload da file malevoli, path traversal, zip bomb e MIME spoofing;
- limiti configurabili di dimensione e numero file;
- segreti solo in configurazione protetta, mai nel repository;
- backup e test di ripristino.

### 11.2 Audit

Registrare almeno:
- chi ha creato/modificato/validato/annullato;
- quando;
- cosa è cambiato (prima/dopo);
- perché;
- da quale documento/evento;
- quale regola/versione è stata applicata;
- quale effetto è stato generato;
- eventuale errore o retry.

Per scritture, registrazioni IVA e chiusure usare eventi append-only o snapshot non sovrascrivibili. Le note libere non sostituiscono un audit.

### 11.3 Qualità e osservabilità

- test unitari per formule e regole fiscali;
- test di integrazione su DB compatibile MySQL/TiDB;
- test di concorrenza e idempotenza;
- test migrazione e compatibilità dati;
- test end-to-end dei flussi più importanti;
- log strutturati e correlation ID;
- metriche su code, errori, tempi e retry;
- backup verificati e procedure di recovery;
- nessun test di scrittura su database di produzione.

### 11.4 Prestazioni

- paginazione server-side per documenti, movimenti e registrazioni;
- query aggregate dedicate e indici motivati;
- evitare N+1 e caricamenti integrali di archivi;
- calcoli di report su query/servizi dedicati;
- caching solo per dati non sensibili e con invalidazione esplicita;
- operazioni documentali pesanti asincrone e con stato persistente.

---

## 12. Roadmap di implementazione

La roadmap è ordinata per dipendenze e riduzione del rischio, non per visibilità grafica. Ogni fase richiede PR piccole, test, verifica regressioni e deploy staging controllato.

### Fase 0 — Stabilizzazione e inventario tecnico
- mappa completa API, entità, tabelle, FK e dati reali;
- verifica schema TiDB e configurazioni di produzione;
- audit dei flussi esistenti e dei test;
- verifica CORS, storage, backup, accessi e deploy;
- inventario dei dati `movimenti_veicolo` e della loro origine;
- verifica che gli originali importati restino conservati dopo conferma.

**Gate:** nessuna migrazione funzionale prima di sapere cosa esiste nei dati reali.

### Fase 1 — Fondazioni documentali e anagrafiche
- archivio originale definitivo e versioni;
- estrazioni tipizzate e parser versionati;
- duplicati semantici e collegamenti rettificativi;
- anagrafica condivisa e riconoscimento;
- fascicolo veicolo e documenti correlati;
- Centro attività per eccezioni.

**Gate:** nessun documento perso, duplicato o trasformato in registrazione senza tracciabilità.

### Fase 2 — Separazione dominio gestionale
- specificare la semantica dei movimenti esistenti;
- definire nuove voci gestionali e scenari;
- migrare i dati storici solo dopo classificazione;
- aggiornare dashboard/report con etichette fonte;
- impedire chiamate in scrittura verso contabilità/IVA/tesoreria.

**Gate:** modificare un valore gestionale non produce alcun effetto contabile/fiscale.

### Fase 3 — Ciclo commerciale e Parco Auto
- trattative acquisto/vendita;
- contratti, caparre, consegne, permute;
- timeline e stati veicolo;
- collegamenti a documenti e fascicoli;
- integrazione con vetrina senza regressioni.

**Gate:** un processo commerciale completo può essere ricostruito senza usare movimenti gestionali come surrogato di documenti o scritture.

### Fase 4 — Tesoreria
- conti finanziari;
- partite e scadenze;
- incassi/pagamenti;
- movimenti e importazione estratti;
- matching e riconciliazione;
- previsione liquidità.

**Gate:** pagamenti parziali/cumulativi e differenze gestiti senza duplicare costi/ricavi.

### Fase 5 — Contabilità generale
- revisione piano conti e causali;
- documenti → proposte contabili;
- collegamento partite e IVA;
- giornale, mastri, partitario;
- assestamenti, rimanenze e cespiti;
- chiusure e bilancio.

**Gate:** quadrature e casi campione riconciliati con il professionista.

### Fase 6 — IVA e regime del margine
- validazione configurazione e metodo effettivo;
- regole versionate 2026/2027;
- classificazioni per veicolo/documento;
- registri e calcoli;
- casi speciali e rettifiche;
- liquidazioni e preparazione adempimenti.

**Gate:** periodi di prova riconciliati con elaborazioni del professionista e fonti ufficiali.

### Fase 7 — Controllo di gestione avanzato
- budget/forecast;
- analisi redditività;
- scenari;
- report direzionali;
- confronti informativi con dati contabili.

**Gate:** ogni report espone definizione e fonte e non confonde margine gestionale, fiscale e utile di bilancio.

### Fase 8 — Multi-azienda e prodotto vendibile
- tenant isolation;
- configurazioni per azienda;
- onboarding;
- ruoli e permessi;
- migrazione dati;
- logging, backup, retention;
- documentazione e supporto.

**Gate:** test di isolamento tra aziende e audit sicurezza completati.

---

## 13. Decisioni aperte e verifiche obbligatorie

| ID | Tema | Stato | Azione necessaria |
|---|---|---|---|
| D01 | Metodo margine adottato da M&C Auto nel 2026 | DA CONFERMARE | Acquisire documentazione e conferma professionista; non dedurre dal software. |
| D02 | Metodo e opzione applicabili dal 01/01/2027 | DA CONFERMARE | Verificare art. 143 T.U. IVA, eventuale opzione analitica e modalità di comunicazione. |
| D03 | Periodicità IVA | DA CONFERMARE | Verifica con professionista e documenti aziendali. |
| D04 | Regime contabile e forma di bilancio della SNC | DA CONFERMARE | Definire obblighi e principi applicabili alla società. |
| D05 | Piano dei conti | DA CONFIGURARE | Confrontare con piano usato dal professionista e mappare conti esistenti. |
| D06 | Rimanenze e criterio di valutazione veicoli | DA CONFERMARE | Definire trattamento civilistico e fiscale. |
| D07 | Gestione acconti/caparre e competenza | DA VALIDARE | Formalizzare casi e documenti. |
| D08 | Permute e IVA | DA VALIDARE | Definire trattamento per casistiche contrattuali. |
| D09 | Conservazione documentale | DA DEFINIRE | Verificare obblighi, durata, formato, integrità, backup e accesso. |
| D10 | Tenant multi-azienda | DECISIONE DI PRODOTTO | Progettare ora; implementare dopo stabilizzazione single-company. |
| D11 | Storico `movimenti_veicolo` | DA AUDITARE | Classificare righe esistenti prima di qualsiasi migrazione. |
| D12 | Storage originale definitivo | PRIORITÀ ALTA | Risolvere il ciclo coda → documento e verificare retention effettiva. |

---

## 14. Criteri di accettazione complessivi

VECTO può essere considerato pronto per un uso contabile/fiscale assistito solo quando:
1. tutti i documenti originali sono conservati, recuperabili e collegati alle registrazioni;
2. i dati estratti sono distinti dai dati verificati;
3. il riconoscimento di controparte e veicolo è tracciato;
4. nessun dato gestionale alimenta automaticamente contabilità o IVA;
5. ogni scrittura è bilanciata, idempotente, riferita a una fonte e storicizzata;
6. le scritture contabilizzate sono corrette con storni/rettifiche;
7. partite, scadenze, pagamenti e movimenti finanziari sono riconciliabili;
8. il registro IVA e il registro del margine sono coerenti con il trattamento effettivo;
9. le regole sono versionate per data di efficacia;
10. i periodi chiusi hanno snapshot e controlli;
11. quadrature contabili e fiscali sono superate o le differenze sono motivate;
12. casi campione sono stati verificati con il professionista incaricato;
13. backup, ripristino, permessi e audit sono testati;
14. non esistono regressioni sulle funzioni esistenti di Parco Auto, permute, vetrina, importazioni e contabilità.

La presenza di una schermata o di un endpoint non equivale al completamento del processo. Il criterio è il flusso end-to-end con dati reali di test, quadrature e audit.

---

## 15. Fonti normative e tecniche di riferimento

Fonti consultate per l'impostazione della specifica (da ricontrollare prima di ogni implementazione fiscale):
- **OIC 12 — Composizione e schemi del bilancio d'esercizio**, Organismo Italiano di Contabilità: https://www.fondazioneoic.eu/wp-content/uploads/2024/09/OIC-12-composizione-e-schemi-del-bilancio-desercizio.pdf
- **D.P.R. 633/1972**, testo vigente al 31 dicembre 2026, Normattiva: https://www.normattiva.it/atto/caricaDettaglioAtto?atto.codiceRedazionale=072U0633
- **D.Lgs. 19 gennaio 2026 n. 10 — Testo unico IVA**, in particolare artt. 143, 144, 145 e 171, Dipartimento Giustizia Tributaria:
  - https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+143
  - https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+144
  - https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+145
- Documentazione tecnica e normativa ufficiale vigente da consultare per fatturazione elettronica, registri, liquidazioni, dichiarazioni, conservazione e specifiche di interscambio.

**Avvertenza:** questa specifica costituisce una base di progettazione software. Le regole fiscali puntuali, le opzioni esercitate dall'impresa e le scritture di assestamento devono essere validate con il commercialista/consulente fiscale prima di produrre adempimenti ufficiali.
