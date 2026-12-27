# VECTO — MVP IVA per M&C Auto

**Data revisione:** 27 dicembre 2026  
**Ambito:** revisione documentale, classificazione IVA, registri acquisti/vendite/margine globale, simulazione liquidazione trimestrale e proposta F24.  
**Fuori ambito:** contabilità generale, causali, piano dei conti, prima nota, partitario, bilancio e autocontabilizzazione.

## 1. Regola di prodotto

La completezza della contabilità generale non è prerequisito per la gestione IVA. L'assenza di causale, scrittura di prima nota o partitario è un'anomalia del modulo contabile, non un errore IVA e non deve bloccare la revisione IVA, la quadratura documentale o le simulazioni IVA. L'audit generale conserva tali anomalie con ambito `CONTABILITA` e priorità specifica; il workspace IVA le esclude dal proprio elenco bloccante.

La validazione IVA, la chiusura/liquidazione fiscale e il versamento F24 restano azioni distinte. Questo ramo contiene test sintetici e predisposizione non persistente; non deve essere usato per validare documenti, confermare liquidazioni o registrare/validare F24 reali.

## 2. Regole di classificazione

| Documento / Natura | Trattamento MVP | Regola automatica |
|---|---|---|
| N5 | Possibile regime del margine | È un indizio, non prova. Massiva ammessa solo con righe esclusivamente N5, imposta zero, esigibilità immediata, direzione certa, fattura supportata, veicolo esistente, provenienza e mancata detrazione documentate, metodo globale confermato e aliquota di riparto |
| Aliquota positiva (es. 4/10/22) | IVA ordinaria o altra disciplina da motivare | Sempre revisione manuale; detraibilità esplicita, mai dedotta |
| N4 | Esente | Revisione manuale; verificare la specifica norma. Non equivale automaticamente a acquisto da soggetto che non ha detratto IVA |
| N3/export | Non imponibile / export | Mai classificare massivamente come margine. Per un bene nel margine globale il costo del bene esportato va escluso dal pool e rettificato nel periodo dell'esportazione; richiede prova doganale/trasporto e collegamento univoco al veicolo. Finché il movimento export dedicato non è implementato, bloccare la liquidazione del periodo interessato |
| N1/N2/N7 | Esclusa/non soggetta/fuori campo secondo causale | Revisione manuale e riferimento normativo; non includere automaticamente nel margine |
| N6 / TD16-TD19 | Reverse charge / integrazione | Percorso distinto dal margine. Richiede aliquota di integrazione, imponibile, debito e detraibilità effettiva; bloccare se non riconciliato |
| TD04/TD08 | Nota credito | Segno negativo e collegamento alla fattura/operazione originaria; nessuna duplicazione del segno |
| TD05/TD09 | Nota debito | Segno positivo e collegamento alla fattura/operazione originaria |
| TD02/TD03 | Acconto/anticipo | Blocco finché non è allocato alla fattura finale e riconciliato; evitare doppio conteggio |
| Permuta | Due cessioni autonome | Due veicoli, due gambe documentali e due valori lordi; mai usare solo il saldo netto |
| UE | Regime del cedente e status del mezzo determinanti | Distinguere acquisto in regime del margine da acquisto intra-UE ordinario/reverse charge; bloccare se status del mezzo nuovo/usato o regime del cedente non è provato |
| Extra-UE/importazione | Dogana e import VAT | Richiede bolletta doganale, valore e trattamento IVA import; non dedurre ammissibilità al margine dal solo fatto che l'IVA import non è detraibile |

Le spese di riparazione e accessorie riferibili al singolo veicolo in margine entrano nel costo al lordo e hanno IVA indetraibile. Le spese generali non specificamente riferibili al veicolo restano fuori dal pool e seguono le regole ordinarie, incluse limitazioni oggettive e pro-rata. Le spese di vendita non diventano costi di acquisto/riattazione per semplice etichetta. SpeseAccessorie e Arrotondamento XML non vanno sommati una seconda volta quando già inclusi nell'imponibile.

## 3. Margine globale e liquidazione

Per i veicoli usati, il metodo globale opera sul periodo mensile o trimestrale coerente con la periodicità IVA applicabile. Formula del periodo:

`Margine = corrispettivi di vendita ammessi - acquisti ammessi - riparazioni ammesse - accessorie di acquisto ammesse ± rettifiche documentate`

L'eccedenza acquisti è riportata al periodo successivo. Il margine positivo è ripartito per aliquota in proporzione ai corrispettivi della stessa aliquota; l'IVA è scorporata dal margine lordo (`IVA = margine lordo × aliquota / (100 + aliquota)`). Il costo dei beni esportati è escluso dal pool e rettificato nel periodo di esportazione. Un export non gestito, una permuta incompleta, un acconto non allocato o una nota non collegata devono bloccare la simulazione completa e il relativo F24.

La liquidazione IVA complessiva deve distinguere:
- IVA sulle vendite ordinarie;
- IVA a debito da reverse charge;
- IVA a credito effettivamente detraibile, inclusa la quota reverse charge spettante;
- IVA sul margine globale;
- credito IVA precedente e credito da riportare;
- eventuali interessi dovuti in base al titolo della periodicità trimestrale.

Un credito di periodo non genera F24 a debito. Il credito riportato deve essere riconciliato al periodo precedente; il primo periodo richiede il saldo iniziale documentato.

## 4. F24: distinzione normativa indispensabile

La periodicità trimestrale del metodo globale del margine non rende automaticamente il commerciante un contribuente trimestrale speciale ex art. 74 DPR 633/1972.

- La configurazione predefinita VECTO è trimestrale per opzione ex art. 7 DPR 542/1999, sulla base della conferma operativa di Simone. La scelta è persistita nella configurazione IVA e accodata alle note di audit; la verifica documentale dei requisiti dell'opzione resta necessaria prima di ogni adempimento effettivo.
- T1, T2 e T3: 6031, 6032 e 6033 rispettivamente. L'1% è calcolato sul debito IVA netto del periodo, dopo credito IVA precedente e scomputi fiscali interni ammessi, più eventuale debito legittimamente differito; l'interesse è arrotondato ai centesimi e sommato alla stessa riga F24, senza codice separato.
- T4 per opzione: non si versa con 6034. Il debito residuo annuale è versato con 6099; l'1% sul conguaglio annuale è calcolato sul saldo IVA effettivamente ancora dovuto dopo crediti/riporti e acconto versato. L'acconto (6035) non è maggiorato dell'1%.
- Il differimento ex art. 7 riguarda i debiti non superiori a 100 euro: T1 può essere sommato a T2, T2 a T3; il debito residuo deve comunque essere versato entro il 16 novembre. Il differito è sommato al debito del periodo in cui viene pagato e l'1% è calcolato una sola volta sul totale da versare.
- Il codice 6034 resta riservato ai trimestrali speciali ex art. 74, comma 4; il regime speciale non è il default e richiede scelta esplicita e verifica dei requisiti.
- I codici 6031, 6032 e 6033 identificano rispettivamente i versamenti IVA del primo, secondo e terzo trimestre.
- Il codice 6034 identifica il versamento IVA del quarto trimestre per le fattispecie trimestrali speciali ex art. 74; non va assegnato automaticamente a M&C Auto.
- Il codice 6099 riguarda il saldo IVA annuale.
- L'interesse dell'1% non va applicato ai regimi speciali ex art. 74, comma 4. Il 27 dicembre l'acconto trimestrale usa 6035, soglia minima 103,29 euro, senza maggiorazione. Le date di pagamento (16 maggio, 20 agosto, 16 novembre, 16 marzo saldo annuale) sono riferimenti nominali: verificare festività, proroghe e calendario ufficiale dell'anno interessato.

La UI F24 di questo ramo è una proposta non persistente: non registra movimenti, non valida pagamenti e non trasmette F24. Se il titolo della periodicità non è confermato, codice e scadenza restano non determinati. Le date mostrate sono riferimenti nominali e devono essere confrontate con lo scadenzario ufficiale, festività e proroghe dell'anno interessato.

## 5. Registri e protocolli

Il registro deve mantenere separati acquisti, vendite ordinarie e movimenti del margine; ogni riga deve rinviare al documento originale, riga XML, direzione, data registrazione, trattamento, detraibilità e riferimento normativo. Le note devono collegarsi alla registrazione originaria.

**Decisione tecnica ancora necessaria prima della persistenza:** definire numerazione progressiva per ciascun registro (acquisti, vendite, margine), reset annuale, data/protocollo di registrazione, gestione delle registrazioni annullate/stornate e concorrenza transazionale. Non assegnare numeri definitivi in anteprima e non riciclare protocolli. La preview può mostrare soltanto il numero proposto, marcato come provvisorio.

## 6. Decisioni richieste a Simone / commercialista

1. Confermare che M&C Auto applica il metodo globale e la relativa decorrenza, con prova dell'opzione e continuità del regime.
2. La conferma operativa ricevuta imposta come default l'opzione art. 7 DPR 542/1999; resta da conservare/verificare la prova formale dell'opzione e i requisiti dimensionali. Il regime speciale art. 74 non è assunto.
3. Confermare il credito IVA iniziale da riportare e i saldi dei periodi non ancora importati.
4. Approvare il trattamento di veicoli acquistati da soggetti con detrazione IVA limitata, leasing/noleggio, franchigia UE e cedenti esenti.
5. Confermare le regole di spese accessorie, riparazioni, garanzie, passaggio di proprietà, trasporto e costi di vendita.
6. Definire i flussi documentali per export, permute, acconti, note, reverse charge, acquisti UE/extra-UE e mezzi di trasporto nuovi.
7. Confermare aliquote e criteri per la ripartizione del margine quando esistono aliquote differenti.
8. Definire la numerazione dei registri e il momento di assegnazione del protocollo.
9. Confermare limiti di detraibilità autoveicoli e pro-rata sulle spese generali.

## 7. Fonti ufficiali consultate

- D.Lgs. 19 gennaio 2026, n. 10, art. 143 (dal 01/01/2027): https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+143
- D.Lgs. 10/2026, art. 171 (decorrenza del Testo unico IVA): https://www.normattiva.it/atto/caricaDettaglioAtto?atto.codiceRedazionale=26G00022
- D.L. 23 febbraio 1995, n. 41, art. 36 (fino al 31/12/2026): https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+36
- Direttiva 2006/112/CE, artt. 314-315 (presupposti UE e base imponibile del regime del margine): https://eur-lex.europa.eu/legal-content/IT/TXT/HTML/?uri=CELEX:02006L0112-20250101
- DPR 14 ottobre 1999, n. 542, art. 7 (opzione trimestrale e maggiorazione 1%): https://www.normattiva.it/uri-res/N2Ls?urn:nir:presidente.repubblica:decreto:1999-10-14;542~art7-com1-leta=
- Agenzia delle Entrate, codici tributo IVA (6031-6034, 6099): https://www1.agenziaentrate.gov.it/servizi/codici/ricerca/elencoTributi.php?Q3=IVA
- Agenzia delle Entrate, esempio compilazione F24 codice 6031: https://www1.agenziaentrate.gov.it/servizi/codici/ricerca/SezioneErario.php?CT=6031&Ord=2129&Q1=Tutte&Q2=&Q3=IVA&Q4=Tutte
- Agenzia delle Entrate, scadenzario trimestrale opzionale (esempio 2026): https://www1.agenziaentrate.gov.it/servizi/scadenzario/main.php?chi=9&come=556&cosa=10045&entroil=16-11-2026&op=4

Le fonti sono riferimenti normativi generali; la qualificazione fiscale della singola fattura e della posizione M&C Auto deve essere confermata dal professionista incaricato. Le scadenze future non si considerano ufficiali finché non pubblicate nello scadenzario dell'anno.
