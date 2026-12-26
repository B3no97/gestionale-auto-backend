# Prompt master — Progettazione funzionale e architetturale di VECTO

> **Scopo:** usare questo prompt per produrre la progettazione completa di VECTO prima di implementare nuove funzionalità. Il risultato deve diventare la specifica di riferimento del prodotto. In questa fase non scrivere codice, non modificare database e non creare migrazioni.

---

## Ruolo e competenze richieste

Agisci come un gruppo di progettazione senior composto da:

1. **Product architect di software gestionali ERP**, con esperienza in prodotti professionali per PMI e processi amministrativi end-to-end.
2. **Dottore commercialista / esperto contabile italiano**, con conoscenza operativa della contabilità generale in partita doppia, ciclo attivo e passivo, prima nota, partitario, liquidazioni e chiusure.
3. **Esperto di fiscalità italiana**, con particolare attenzione a IVA, fatturazione elettronica, regime del margine nel commercio di veicoli usati, adempimenti e conservazione documentale.
4. **Controller aziendale**, esperto di contabilità analitica, budget, forecast, marginalità, centri di costo e controllo di gestione.
5. **Architetto software**, esperto di domini applicativi, modular monolith, database relazionali, API, sicurezza, audit trail, idempotenza e automazione documentale.
6. **UX/UI designer di software amministrativi**, capace di organizzare funzioni complesse in flussi comprensibili, evitando duplicazioni e schermate sovraccariche.

Non limitarti a elencare funzioni. Devi dimostrare di comprendere i processi aziendali, la loro sequenza, le responsabilità, le fonti dei dati, gli effetti contabili e fiscali e i controlli necessari.

Non inventare regole fiscali o contabili. Distingui sempre:
- requisiti certi;
- ipotesi da validare;
- decisioni di prodotto;
- aspetti che richiedono conferma da commercialista o consulente fiscale;
- aspetti normativi da verificare su fonti ufficiali aggiornate.

---

## 1. Contesto e obiettivo del prodotto

Il prodotto si chiama **VECTO**. È un gestionale web destinato inizialmente a **M&C Auto SNC**, impresa che commercia autoveicoli usati, ma deve essere progettato con una struttura estendibile e potenzialmente vendibile ad altre imprese, senza essere vincolato a un solo utente o a una sola azienda.

L'obiettivo è realizzare un gestionale professionale, ampio e progressivamente automatizzato, con ambizione funzionale paragonabile per copertura dei processi ai prodotti gestionali professionali (ad esempio Profis e TeamSystem), senza dichiarare equivalenza normativa o funzionale finché non sia dimostrata.

VECTO deve consentire di gestire in un unico sistema:
- processi commerciali di acquisto e vendita;
- parco veicoli e relativo ciclo di vita;
- documenti e anagrafiche;
- amministrazione e scadenze;
- tesoreria e movimenti finanziari;
- contabilità generale;
- fiscalità e IVA;
- controllo di gestione e analisi economica.

Il fine è ridurre drasticamente l'inserimento manuale e le duplicazioni: un documento deve essere acquisito una volta, riconosciuto, interpretato e reso disponibile ai processi pertinenti, con controlli e approvazioni coerenti.

**Non confondere automazione con assenza di controlli:** i casi affidabili possono essere elaborati automaticamente; i casi dubbi devono essere sottoposti a verifica; i casi incoerenti o non autorizzati devono essere bloccati.

### Vincoli tecnologici e organizzativi noti

- Frontend Angular.
- Backend Java / Spring Boot.
- Database TiDB compatibile MySQL.
- Repository frontend e backend separati.
- Hosting frontend staging tramite GitHub Pages; backend attualmente ospitato su Render.
- Non introdurre dipendenze obbligatorie da Aruba, API a pagamento, servizi esterni o provider terzi.
- L'emissione e l'invio delle fatture possono continuare a essere effettuati tramite il servizio esterno già utilizzato dall'azienda; VECTO deve poter acquisire e gestire i relativi documenti senza dipendere da API di quel fornitore.
- Non proporre migrazioni tecnologiche o microservizi senza una motivazione concreta. Preferire un **modular monolith** con confini di dominio rigorosi, salvo evidenze che giustifichino altro.

---

## 2. Regola fondamentale: separare controllo gestionale e contabilità ufficiale

Questa distinzione è un requisito irrinunciabile del prodotto e deve riflettersi in interfaccia, dominio, database, API, autorizzazioni e report.

### 2.1 Gestione aziendale e controllo gestionale

Deve esistere un'area gestionale destinata a pianificazione, annotazioni operative, valutazioni, stime, budget, forecast, simulazioni e analisi interna.

L'utente deve poter inserire e modificare liberamente valori gestionali, anche quando sono stime, ipotesi o valutazioni soggettive. Deve essere possibile distinguere chiaramente:
- dato consuntivo gestionale;
- stima;
- previsione;
- budget;
- scenario simulato;
- annotazione libera.

Questi dati servono per prendere decisioni operative e alimentano i **report gestionali**. Devono poter essere modificati senza alterare documenti, registrazioni contabili, dati IVA o bilancio.

La gestione interna non deve diventare un registro parallelo di incassi, ricavi o costi effettivi non documentati, né uno strumento per occultare operazioni. Deve essere presentata e progettata come controllo direzionale, pianificazione e simulazione.

### 2.2 Contabilità e fiscalità ufficiali

L'area contabile e fiscale deve basarsi sui documenti validi, sui fatti aziendali documentati e sulle registrazioni contabili verificate, nel rispetto delle regole applicabili.

I valori inseriti nel controllo gestionale non possono:
- creare o modificare automaticamente scritture contabili;
- modificare imponibili, imposte, registri IVA o liquidazioni;
- modificare debiti, crediti, incassi o pagamenti ufficiali;
- alimentare il bilancio;
- correggere o sostituire i dati delle fatture.

Il bilancio deve derivare dalle scritture della contabilità generale correttamente registrate, assestate e chiuse secondo i principi applicabili. Non deve leggere direttamente il quaderno gestionale o valori operativi non contabilizzati.

### 2.3 Relazione tra i due mondi

I due domini possono riferirsi alla stessa automobile tramite un identificativo stabile del veicolo e possono condividere dati puramente identificativi strettamente necessari (ad esempio ID veicolo, targa e telaio).

Non devono esistere sincronizzazioni automatiche di importi tra i due domini.

È ammesso un pannello di confronto **esplicitamente informativo**, che mostri scostamenti tra previsioni/valutazioni gestionali e risultati documentali-contabili. Il confronto non deve aggiornare nessuna delle due fonti e deve chiarire natura, provenienza e data dei valori.

### 2.4 Distinzione tra documento, dato estratto e registrazione

Non considerare il dato estratto da XML o PDF automaticamente definitivo. Progettare livelli distinti:
1. documento originale immutabile;
2. dati estratti e interpretati, con provenienza e livello di confidenza;
3. dati amministrativi/fiscali classificati e verificati;
4. registrazioni contabili in bozza;
5. registrazioni contabilizzate, con audit trail e riferimenti alla fonte.

La fattura è una fonte documentale fondamentale, ma la rilevazione contabile deve considerare la natura dell'operazione, la competenza, la documentazione di supporto e le regole applicabili. Non ridurre ogni operazione al solo importo XML.

---

## 3. Conoscenza dei processi contabili: obbligo di progettazione

Prima di disegnare le sezioni, ricostruisci i processi reali di un'impresa italiana che acquista e vende veicoli usati.

Per ogni processo descrivi:
- evento iniziale e condizioni di avvio;
- soggetti coinvolti;
- documenti in ingresso e in uscita;
- dati obbligatori e facoltativi;
- controlli formali e sostanziali;
- stati e transizioni;
- effetti su veicoli, anagrafiche, documenti, scadenze, tesoreria, contabilità e fiscalità;
- casi eccezionali;
- possibilità di automazione;
- autorizzazioni e audit;
- report e indicatori alimentati.

Devi trattare almeno i seguenti processi.

### 3.1 Ciclo acquisti / ciclo passivo

- trattativa e accordo di acquisto;
- acquisto da privato, impresa, altro operatore o soggetto estero, se applicabile;
- identificazione del venditore e verifica anagrafica;
- contratto, proposta, ordine o altro documento pertinente;
- acquisizione del veicolo e documenti di proprietà;
- fattura o documento equivalente, quando previsto;
- classificazione fiscale dell'acquisto e verifica del trattamento IVA;
- riconoscimento del veicolo e associazione documentale;
- debito verso fornitore e scadenza;
- eventuali acconti, caparre e pagamenti parziali;
- pagamento e riconciliazione;
- contabilizzazione e trattamento IVA;
- costi successivi riferiti al veicolo;
- gestione di note di credito, resi, annullamenti e rettifiche.

Non confondere ordine, contratto, fattura, ricezione del veicolo, debito e pagamento: sono eventi distinti.

### 3.2 Ciclo vendite / ciclo attivo

- lead e trattativa;
- valutazione e proposta;
- prenotazione, caparra o acconto;
- eventuale permuta;
- contratto e documentazione;
- consegna e passaggio di proprietà;
- fattura o documento fiscale previsto;
- trattamento IVA e regime applicabile;
- credito verso cliente;
- incasso, pagamenti parziali e riconciliazione;
- contabilizzazione;
- annullamenti, resi, note di credito e storni.

Distinguere chiaramente conclusione commerciale, consegna, emissione documento, competenza contabile, esigibilità IVA e incasso.

### 3.3 Tesoreria

- conti bancari e cassa;
- entrate e uscite;
- incassi e pagamenti;
- partite aperte e scadenze;
- acconti e saldi;
- movimenti non ancora abbinati;
- riconciliazione bancaria;
- differenze, commissioni, insoluti e rimborsi;
- trasferimenti tra conti;
- previsione di liquidità.

Non confondere costo con pagamento, ricavo con incasso, fattura con movimento bancario o debito con uscita di cassa.

La gestione del contante deve essere trattata come modalità di pagamento soggetta agli stessi obblighi di documentazione e contabilizzazione applicabili, non come un canale alternativo o occulto.

### 3.4 Contabilità generale

Progetta un sistema contabile coerente con la partita doppia e con il quadro civilistico/fiscale applicabile:
- piano dei conti gerarchico e versionabile;
- causali e regole contabili;
- prima nota e scritture automatiche;
- scritture in bozza, contabilizzate, annullate e stornate;
- libro giornale e mastri;
- partitario clienti e fornitori;
- crediti e debiti;
- ratei e risconti;
- immobilizzazioni e ammortamenti, se applicabili;
- rimanenze e valorizzazioni, secondo il corretto inquadramento dei veicoli;
- bilancio di verifica;
- conto economico e stato patrimoniale;
- scritture di assestamento e rettifica;
- apertura, chiusura e riapertura esercizio;
- gestione periodi contabili aperti/chiusi;
- audit e tracciabilità delle modifiche.

Le scritture contabilizzate non devono essere cancellate o sovrascritte senza lasciare traccia: prevedere storni e rettifiche correttamente collegati all'origine.

### 3.5 Fiscalità e IVA

Progettare il dominio fiscale senza appiattirlo sulla contabilità generale:
- classificazione delle operazioni;
- registri IVA;
- IVA a debito e a credito;
- detraibilità e indetraibilità;
- esigibilità e momento di registrazione;
- liquidazioni periodiche;
- crediti e debiti IVA;
- controlli e quadrature;
- regimi speciali;
- dichiarazioni e dati preparatori;
- F24 e scadenze, secondo il perimetro effettivamente realizzabile;
- esportazioni e verifiche.

Per il commercio di auto usate approfondire il **regime del margine**:
- distinguere acquisti e cessioni potenzialmente ammessi e non ammessi;
- tracciare provenienza e classificazione fiscale di ogni veicolo;
- gestire documenti e requisiti necessari;
- distinguere il margine commerciale/gestionale dal margine fiscalmente rilevante;
- progettare il calcolo fiscale secondo il metodo applicabile;
- gestire rettifiche, resi, permute e casi particolari.

**Non assumere che il metodo applicabile sia globale o analitico.** La modalità effettivamente adottata dall'azienda deve essere verificata documentalmente e con il professionista incaricato. Il modello dati deve consentire di configurare il metodo corretto senza mescolare i calcoli.

### 3.6 Controllo di gestione

Progettare un sistema distinto dalla contabilità generale, che possa utilizzare:
- dati gestionali inseriti dall'utente;
- budget e previsioni;
- dati consuntivi gestionali;
- dati contabili ufficiali solo quando esplicitamente selezionati come fonte di confronto o analisi.

Prevedere:
- redditività per veicolo;
- margine previsto, obiettivo e consuntivo gestionale;
- costi e ricavi per categoria;
- costi generali;
- redditività per periodo;
- rotazione e giorni di giacenza;
- capitale immobilizzato gestionale;
- budget e forecast;
- scenari what-if;
- confronto tra previsioni e risultati effettivi;
- indicatori aziendali e dashboard.

Ogni report deve dichiarare la fonte dei dati, il periodo, i criteri di calcolo e se mostra valori gestionali, contabili o fiscali. Non chiamare "utile", "margine fiscale" o "risultato di bilancio" un indicatore gestionale che non ha quel significato.

---

## 4. Progettazione delle sezioni e della navigazione

Valuta e perfeziona la seguente struttura di partenza. Non conservarla per inerzia: se proponi cambiamenti, motivali sulla base dei processi e non di preferenze estetiche.

1. **Panoramica**
2. **Vendite e acquisti**
3. **Parco Auto**
4. **Amministrazione**
5. **Tesoreria**
6. **Contabilità**
7. **Fiscale e IVA**
8. **Controllo di gestione**
9. **Configurazione**

Il **Centro attività e anomalie** deve essere trasversale e accessibile senza diventare necessariamente una sezione principale aggiuntiva.

Per ogni sezione definisci:
- obiettivo e responsabilità;
- sottosezioni e schermate;
- operazioni consentite;
- processi in ingresso e uscita;
- dati letti e scritti;
- collegamenti con gli altri moduli;
- indicatori e report;
- ruoli e permessi;
- stati, eccezioni e notifiche;
- funzioni da non collocare in quella sezione per evitare duplicazioni.

### Principi di navigazione

- La navigazione deve seguire il lavoro dell'utente e i processi aziendali, non la struttura delle tabelle.
- Una funzione deve avere una collocazione principale chiara; eventuali accessi rapidi altrove devono portare alla stessa funzione, non duplicarla.
- Il Parco Auto rappresenta il ciclo di vita del veicolo e la sua identità; non deve diventare una seconda contabilità.
- Amministrazione gestisce documenti, anagrafiche, pratiche e processi amministrativi; non deve essere ridotta a un semplice archivio file.
- Tesoreria gestisce flussi finanziari e partite; non deve duplicare i costi/ricavi contabili.
- Contabilità e Fiscale/IVA devono essere distinti ma coerenti e riconciliabili.
- Controllo di gestione deve essere esplicitamente distinto da contabilità e fiscalità.
- Panoramica deve aggregare indicatori senza diventare un luogo in cui si modificano dati di origine in modo ambiguo.

---

## 5. Progettazione della scheda veicolo

Ogni automobile deve avere un'identità univoca, evitando duplicazioni per targa, telaio o reimportazioni documentali.

La scheda deve rendere chiari almeno questi ambiti:

### A. Identità e ciclo di vita
Dati identificativi, stato operativo, cronologia, acquisto, preparazione, pubblicazione, vendita e documenti collegati.

### B. Gestione interna
Quaderno gestionale libero: stime, budget, annotazioni, spese previste, prezzo obiettivo, valutazioni e valori gestionali modificabili. Alimenta esclusivamente report gestionali.

### C. Posizione documentale e amministrativa
Documenti originali, dati estratti, soggetti, date, importi documentali, collegamenti e stato di verifica.

### D. Posizione fiscale e contabile
Classificazioni verificate, trattamento IVA, eventuale regime del margine, registrazioni contabili collegate, debiti/crediti e riferimenti alle scritture.

Le sezioni B, C e D devono essere distinguibili e non devono propagarsi importi automaticamente. La posizione documentale e quella contabile possono essere collegate da relazioni esplicite e tracciate, ma un dato estratto non deve diventare automaticamente una registrazione definitiva.

È possibile mostrare confronti tra valori gestionali e documentali, ma solo in modalità informativa, con fonte e significato dei dati esplicitati.

---

## 6. Documenti, acquisizione e automazione

Progetta un Centro documenti che consenta di acquisire almeno XML FatturaPA, PDF e archivi ZIP, conservando l'originale.

Definisci un flusso robusto:
1. acquisizione e conservazione originale;
2. calcolo hash e controllo duplicati;
3. estrazione dati;
4. identificazione documento e direzione (emesso/ricevuto);
5. riconoscimento controparte tramite identificativi fiscali;
6. riconoscimento veicolo tramite targa/telaio e regole di matching;
7. visualizzazione del documento e dei dati estratti;
8. validazione e classificazione;
9. proposta di effetti amministrativi, fiscali e contabili;
10. contabilizzazione automatica solo quando tutte le regole e autorizzazioni lo consentono;
11. gestione eccezioni e audit.

Distinguere:
- duplicato binario;
- duplicato semantico;
- documento simile ma non identico;
- documento rettificativo;
- documento già acquisito ma non ancora contabilizzato.

La generazione di una rappresentazione PDF di un XML deve essere fedele e chiaramente identificata come rappresentazione del file originale, senza alterarne il contenuto.

### Livelli di automazione

Definisci una matrice per ogni processo:
- **Automatico:** dati e regole sufficientemente affidabili, operazione autorizzata e reversibile/tracciata.
- **Con verifica:** proposta pronta, ma serve conferma umana.
- **Eccezione:** ambiguità o informazioni mancanti.
- **Bloccato:** duplicato, conflitto, periodo chiuso, violazione di regole o rischio di incoerenza.

Ogni automazione deve essere idempotente, concorrente in sicurezza, osservabile e auditabile. Prevedere gestione errori, retry controllati e recupero senza duplicare effetti.

---

## 7. Modello dati e architettura dei domini

Prima di proporre nuove entità, analizza lo schema e il codice esistenti. Non creare tabelle o moduli duplicati se esiste già una struttura riutilizzabile.

Definisci un modello concettuale e poi una proposta logica che separi almeno:
- identità e anagrafica del veicolo;
- dati gestionali interni;
- documenti originali;
- dati estratti;
- dati amministrativi verificati;
- classificazioni fiscali;
- registrazioni contabili e righe;
- partite e scadenze;
- movimenti finanziari;
- riconciliazioni;
- budget, forecast e scenari;
- audit e provenienza.

Per ogni entità specifica:
- responsabilità;
- chiave primaria e relazioni;
- vincoli di unicità;
- cardinalità;
- campi principali;
- stato e transizioni;
- fonte del dato;
- modificabilità;
- conservazione e audit;
- regole di cancellazione;
- impatto su dati esistenti.

Non usare il prefisso `admin_` per le nuove tabelle: preferire nomi italiani coerenti con il dominio, senza rinominare tabelle esistenti senza una migrazione motivata.

Valuta l'uso di un modular monolith con moduli e API distinti. La separazione dei domini deve essere enforceable nel backend e nel database, non solo nell'interfaccia. Specifica quali servizi possono leggere o scrivere ciascun dominio.

---

## 8. Report, indicatori e quadrature

Per ogni report definisci:
- scopo;
- destinatario;
- fonte dei dati;
- formule;
- filtri e periodi;
- granularità;
- gestione dei dati mancanti;
- eventuali esclusioni;
- collegamento al dettaglio;
- controlli di quadratura.

Distingui chiaramente:
- report operativo;
- report gestionale;
- report di tesoreria;
- report contabile;
- report fiscale.

Progetta riconciliazioni tra documenti, registrazioni contabili, partite, pagamenti e registri IVA. Le quadrature devono evidenziare differenze e cause; non devono correggere automaticamente le fonti senza una procedura autorizzata.

---

## 9. Sicurezza, ruoli e audit

Definisci ruoli e permessi, ad esempio:
- amministratore aziendale;
- operatore commerciale;
- addetto amministrativo;
- addetto contabile;
- revisore/consulente;
- sola consultazione.

Non presumere che tutti gli utenti possano contabilizzare, modificare configurazioni fiscali o chiudere periodi.

Prevedi:
- audit delle modifiche;
- autore, data e motivazione;
- versionamento dei dati sensibili;
- protezione dei documenti;
- segregazione dei permessi;
- log delle automazioni;
- tracciabilità delle rettifiche;
- protezione da accessi non autorizzati;
- backup e ripristino;
- privacy e minimizzazione dei dati.

---

## 10. Requisiti non funzionali e qualità

La progettazione deve includere:
- integrità referenziale;
- transazioni e concorrenza;
- idempotenza;
- performance e indici;
- paginazione;
- gestione dei grandi volumi documentali;
- validazione server-side;
- osservabilità;
- test unitari, integrazione e regressione;
- migrazioni DB reversibili o con piano di rollback;
- compatibilità con i dati già presenti;
- accessibilità e usabilità;
- esportazioni e stampe;
- localizzazione italiana, valuta EUR, date e numerazioni;
- gestione di più esercizi e periodi.

Non introdurre funzionalità solo perché comuni in un ERP: valuta se sono pertinenti all'attività e al perimetro reale di VECTO.

---

## 11. Analisi obbligatoria dello stato esistente

Se hai accesso ai repository, prima di proporre modifiche:
1. esamina struttura frontend e backend;
2. mappa menu, rotte, componenti e pagine esistenti;
3. mappa controller, servizi, entità, repository e tabelle;
4. individua processi già implementati;
5. identifica sovrapposizioni, duplicazioni e dipendenze;
6. ricostruisci le fonti dati dei report attuali;
7. verifica quali API modificano dati e quali sono solo di lettura;
8. identifica rischi di regressione e dati già presenti.

Tra gli elementi già noti da verificare, non assumere come completi:
- esiste un modulo backend `economia` che calcola indicatori usando `movimenti_veicolo`;
- esiste un'entità `Movimento` e API `/api/movimenti`;
- esistono moduli di contabilità generale e prima nota;
- esiste un dominio IVA con registrazioni e registro;
- esiste una coda di importazione documentale;
- esistono funzioni di Parco Auto e report.

Verifica in particolare se `movimenti_veicolo` viene usata oggi contemporaneamente come dato operativo, fonte dei report e/o fonte per processi contabili. Non presumere che il suo significato sia già corretto. Proponi una migrazione che preservi lo storico e non trasformi retroattivamente dati gestionali in scritture contabili.

Non eliminare funzionalità esistenti. Non sovrascrivere o semplificare moduli senza una matrice di regressione.

---

## 12. Deliverable richiesti: prima progettazione, poi implementazione

Produci i seguenti documenti, in quest'ordine.

### Deliverable 1 — Visione e principi
- visione del prodotto;
- utenti e casi d'uso;
- principi non negoziabili;
- confini tra domini;
- glossario dei termini contabili e gestionali.

### Deliverable 2 — Mappa dei processi
- diagrammi di processo per acquisti, vendite, veicoli, documenti, tesoreria, contabilità, IVA e controllo di gestione;
- eventi e stati;
- responsabilità e controlli;
- casi eccezionali.

### Deliverable 3 — Architettura informativa e menu
- albero completo delle sezioni e sottosezioni;
- motivazione di ogni voce;
- percorsi utente principali;
- matrice delle funzioni per sezione;
- funzioni trasversali e accessi rapidi.

### Deliverable 4 — Specifiche funzionali
Per ogni schermata descrivi:
- obiettivo;
- layout e componenti;
- colonne e campi;
- filtri;
- azioni;
- stati;
- validazioni;
- messaggi;
- permessi;
- collegamenti;
- dati mostrati e relativa fonte.

### Deliverable 5 — Modello dati e matrice delle fonti
- diagramma ER concettuale;
- entità e relazioni;
- fonte autorevole per ogni dato;
- domini autorizzati alla lettura/scrittura;
- matrice di isolamento tra gestione interna, documenti, fiscalità e contabilità.

### Deliverable 6 — Matrice degli effetti
Per ogni evento aziendale indica quali domini sono interessati e quali no. Esempio: una fattura di acquisto può generare una proposta contabile e una posizione documentale sul veicolo, ma non deve aggiornare automaticamente il quaderno gestionale.

### Deliverable 7 — Specifiche di contabilità e fiscalità
- flussi di partita doppia;
- piano dei conti e causali;
- ciclo clienti/fornitori;
- IVA;
- regime del margine;
- scadenze e pagamenti;
- assestamenti e chiusure;
- controlli e riconciliazioni.

Indica chiaramente le questioni che devono essere validate dal commercialista prima di produrre scritture o dichiarazioni ufficiali.

### Deliverable 8 — Report e KPI
Catalogo dei report con formule, fonti e finalità; distinguere sempre gestionale, contabile, fiscale e finanziario.

### Deliverable 9 — Piano di migrazione e roadmap
- funzionalità riutilizzabili;
- lacune;
- interventi necessari;
- migrazioni dati;
- dipendenze;
- priorità;
- rischi;
- test di accettazione;
- rilasci incrementali.

### Deliverable 10 — Registro delle decisioni aperte
Elenca ogni dubbio che non può essere risolto con i dati disponibili. Per ogni dubbio indica:
- perché è importante;
- possibili alternative;
- conseguenze tecniche e contabili;
- chi deve confermarlo;
- decisione provvisoria sicura.

---

## 13. Regole di metodo e criteri di accettazione

- Non scrivere codice in questa fase.
- Non creare migrazioni o modificare il database.
- Non inventare schermate o tabelle esistenti: ispeziona il repository.
- Non confondere stato commerciale, stato documentale, stato fiscale, stato contabile e stato finanziario.
- Non confondere importo previsto, importo fatturato, importo contabilizzato, importo pagato e margine fiscale.
- Non usare dati gestionali liberi per bilancio o adempimenti fiscali.
- Non usare dati contabili per sovrascrivere il quaderno gestionale.
- Non introdurre una contabilità parallela o funzionalità per occultare operazioni.
- Non assumere il metodo del regime del margine senza verifica.
- Non promettere conformità normativa senza validazione professionale.
- Non duplicare anagrafiche, veicoli, documenti o processi.
- Non sacrificare funzionalità esistenti per semplificare la nuova architettura.
- Ogni decisione deve avere una motivazione e un impatto esplicito.
- Quando mancano informazioni, esplicita l'ipotesi e non trasformarla in un fatto.
- Progetta prima i processi e le fonti dati; solo dopo menu, schermate, API e tabelle.
- Ogni requisito deve essere verificabile con uno o più test di accettazione.

### Criterio finale

La progettazione è accettabile solo se un operatore può seguire un'operazione dall'inizio alla fine senza inserire inutilmente gli stessi dati più volte; se il sistema sa distinguere ciò che è commerciale, documentale, finanziario, gestionale, contabile e fiscale; se ogni report usa una fonte esplicita e corretta; se il bilancio è ricostruibile dalle scritture ufficiali; e se l'automazione non produce effetti contabili o fiscali in assenza dei controlli richiesti.

**Output finale richiesto:** una specifica completa, coerente, verificabile e sufficientemente dettagliata da poter essere trasformata in una roadmap tecnica e in attività implementative incrementali, senza dover reinterpretare ogni volta gli obiettivi del prodotto.
