# Analisi tributaria IVA — commercio di veicoli usati

**Versione di lavoro: 26 dicembre 2026.** Documento tecnico di supporto al software, non parere professionale né attestazione dell'ammissibilità fiscale dei singoli veicoli.

## 1. Regola applicativa VECTO approvata da Simone

- Natura **N5**: unico codice che può generare una proposta automatica di registro del margine; richiede comunque verifica della tipologia del documento, della controparte, del bene e del collegamento al veicolo.
- Aliquote 22%, 10%, 4% o qualsiasi Natura diversa da N5: nessuna classificazione fiscale automatica. Simone deve esaminare la fattura/riga e scegliere la destinazione contabile/fiscale motivata. L'interfaccia espone affiancati lo scenario margine globale e quello ordinario.
- La scelta di un registro non modifica la Natura XML né autorizza da sola il trattamento fiscale: la coerenza tra natura, presupposti oggettivi/soggettivi e documenti è un blocco server-side.
- Massiva: solo N5 con imposta zero, esigibilità immediata, direzione certa e collegamento già documentato a veicolo e aliquota applicabile. Ogni altro caso va gestito singolarmente.

## 2. Norme verificabili e limiti temporali

Per operazioni fino al 31 dicembre 2026 il riferimento nazionale verificato è l'art. 36 del D.L. 23 febbraio 1995, n. 41, nel testo modificato dal D.L. 30 giugno 2025, n. 95, art. 9. Il comma 1 riguarda beni mobili usati suscettibili di reimpiego nello stato originario o previa riparazione, acquistati presso privati in Italia o in altro Stato UE; considera assimilati gli acquisti da cedenti che non hanno potuto detrarre l'imposta, da soggetti UE in franchigia e da soggetti che hanno applicato il regime del margine. Il comma 6 prevede per i veicoli usati il metodo globale sul periodo mensile o trimestrale, salvo opzione per il metodo analitico del comma 1 secondo le modalità di legge; l'eccedenza acquisti rispetto alle vendite è riportabile al periodo successivo. Il comma 6 esclude l'opzione per l'IVA ordinaria di cui al comma 3 quando si applica il metodo globale. La scelta manuale richiesta a Simone non è quindi una libera opzione fiscale per ogni fattura: è una valutazione documentale se il bene/operazione rientra o meno nei presupposti del regime globale già adottato.

Fonti primarie:
- Art. 36 D.L. 41/1995, testo vigente al 26/12/2026: https://def.giustiziatributaria.gov.it/DocTribFrontend/executePrintArticolo.do?FROM_SEARCH=true&codiceOrdinamento=0000000000000360000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000&id=%7B78FDA426-C61C-4639-B0EF-606B08E77957%7D&idAttoNormativo=%7B4EB2171D-4ECA-418D-AF4D-D1DE26DD24A1%7D&numeroArticolo=Articolo+36
- Direttiva 2006/112/CE, artt. 314, 315 e 318: https://eur-lex.europa.eu/eli/dir/2006/112/oj/ita
- Guida Agenzia Entrate alla compilazione FE, versione 1.9: https://www.agenziaentrate.gov.it/portale/documents/20143/451259/Guida_compilazione-FE-Esterometro-V_1.9_2024-03-05.pdf
- Circolare Ministero Finanze 177/1995, par. 4.1.1 (costi di acquisto, riparazione/accessori al lordo e spese generali): https://def.finanze.it/DocTribFrontend/getPrassiDetail.do?id=%7B5F411EFF-C103-415E-BDE0-15A949652584%7D

**Attenzione 2027:** l'art. 170 del D.Lgs. 19 gennaio 2026, n. 10 (Testo unico IVA) dispone l'abrogazione dal 1° gennaio 2027 dell'art. 36 D.L. 41/1995. VECTO non deve riutilizzare automaticamente i riferimenti numerici del 2026 per documenti 2027: occorre una versione normativa distinta, con rinumerazione e verifica del testo coordinato. Fonte: https://def.finanze.it/DocTribFrontend/executePrintArticolo.do?codiceOrdinamento=0000000000001700000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000&id=%7B404D429C-0000-C31B-ADB1-E44ECC2A8348%7D

**Raccordo normativo 2027 verificato:** il riferimento principale del regime del margine diventa l'art. 143 del D.Lgs. 10/2026 (in vigore dal 1° gennaio 2027), che riproduce il metodo globale trimestrale, il riporto dell'eccedenza acquisti e l'esclusione/rettifica del costo dei beni esportati. La disciplina delle esenzioni è ricollocata nell'art. 37; la fattispecie che nel 2026 è art. 10, n. 27-quinquies (beni acquistati/importati senza diritto alla detrazione totale) è ora art. 37, comma 1, lettera gg), con rinvio agli artt. 56, 58 e 59. VECTO richiede il riferimento normativo esplicito e la prova documentale; non deduce l'ammissibilità da N4 da solo. Fonti ufficiali: https://def.finanze.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+143&codiceOrdinamento=0000000000001430000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000&id=%7B404D429C-0000-C31B-ADB1-E44ECC2A8348%7D e https://def.finanze.it/DocTribFrontend/executePrintArticolo.do?articolo=Articolo+37&codiceOrdinamento=0000000000000370000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000&id=%7B404D429C-0000-C31B-ADB1-E44ECC2A8348%7D

## 3. N5: segnale, non prova conclusiva

La guida FE dell'Agenzia descrive N5 come “regime del margine / IVA non esposta in fattura”; il codice è utilizzato anche per il regime speciale delle agenzie di viaggio (art. 74-ter). Pertanto N5 non prova da solo che la riga riguardi un veicolo usato ammissibile. Verificare:
- descrizione e identificazione del bene, targa/VIN e natura di bene usato riutilizzabile;
- identità e regime del cedente e annotazione/dicitura di margine;
- fattura completa e documenti di provenienza/precedenti passaggi;
- che N5 non si riferisca a servizi/agenzie di viaggio o ad altra operazione;
- corrispondenza tra importo lordo XML, documento, pagamento e veicolo.

Per le vendite N5 l'importo documentale è lordo e l'imposta non è esposta separatamente. Per gli acquisti N5 non nasce IVA detraibile.

## 4. Matrice tributaria e controlli

| Caso | Trattamento / effetto | Stato VECTO |
|---|---|---|
| Acquisto veicolo da privato IT/UE | Prezzo di acquisto nel pool margine; nessuna IVA a credito | Ammissibile se documentato; VIN e prova cedente obbligatori |
| Acquisto da rivenditore con N5 | Costo lordo nel pool; nessuna IVA a credito | Proposta N5, verifica che sia veicolo e non 74-ter |
| Acquisto da soggetto UE in franchigia | Può rientrare nei presupposti; verificare regime del cedente e bene | Manuale, evidenza documentale obbligatoria |
| Acquisto da soggetto esente art. 10, n. 27-quinquies | Può rientrare nei presupposti se l'esenzione deriva dalla mancata detrazione a monte | Manuale; riferimento normativo e fattura da verificare |
| Acquisto con IVA ordinaria esposta | Non si presume ammissibile al margine; IVA credito solo nella misura spettante se regime ordinario applicabile | Manuale; origine, detraibilità e precedente uso del bene da verificare |
| Acquisto intra-UE di veicolo usato | Dipende da regime del cedente; fattura N5 e cessione ordinaria hanno conseguenze diverse | Blocco se TD18/reverse/inversione o regime non chiaro; verificare status di mezzo usato e territorialità |
| Mezzo di trasporto “nuovo” ai fini IVA | Regole speciali intra-UE, non assimilare automaticamente al margine | Blocco e verifica specialistica |
| Importazione extra-UE | Dazio/import VAT e regime del bene richiedono trattamento separato; non dedurre margine dal solo fatto che l'IVA import è indetraibile | Blocco fino a regola dedicata e bolletta doganale |
| Vendita N5 | Corrispettivo lordo al pool margine; nessuna IVA separata in fattura | Proposta automatica solo con veicolo, documenti e aliquota |
| Vendita ordinaria | IVA a debito sul corrispettivo imponibile secondo aliquota | Solo se il veicolo/operazione non è assoggettato al globale margine o altra base legale verificata |
| Riparazioni/riattazione riferibili al veicolo in margine | Costo al lordo; IVA indetraibile ex art. 36, c. 4 | Ammesse nel pool solo se inerenza specifica provata; detraibilità a 0 |
| Accessorie di acquisizione (trasporto, agenzia, perizia, oneri inerenti) | Possono aumentare il costo del bene, al lordo IVA | Manuale, documentare inerenza alla fase di acquisto |
| Spese generali non riferibili a uno specifico veicolo | Fuori dal pool margine; detrazione secondo regole generali, limiti e pro-rata | Ordinario, detraibilità esplicita; mai imputare al margine per automatismo |
| Costi legati alla vendita (garanzie/accessori/trasferimento al compratore) | Non assimilare automaticamente alle accessorie di acquisto/riattazione | Blocco/manuale; valutare regime ordinario e giurisprudenza |
| Reverse charge N6 | Debito e credito secondo regole ordinarie e detraibilità; non è N5 | Blocco nel pool margine automatico |
| N3 esportazioni/non imponibili | Effetto e prova dell'esportazione; per margine globale l'art. 36, c. 6 prevede esclusione del costo del bene esportato e rettifica acquisti | Blocco finché non è implementato il trattamento export con VIN e rettifica costo |
| N4 esente | Nessuna IVA esposta; verificare norma esenzione e se è specificamente art. 10, n. 27-quinquies | Manuale; non equiparare tutte le N4 a veicoli ammissibili |
| N1/N2 fuori campo/non soggette | Nessuna IVA esposta; dipende dalla causa e territorialità | Manuale; bloccare il margine automatico |
| Note credito/debito | Rettifica in diminuzione/aumento della riga/operazione originaria, con riferimento e segno coerente | Richiedere documento origine; nota credito con segno negativo nel calcolo, nota debito positivo |
| Permuta | Due cessioni autonome da identificare e valorizzare separatamente: veicolo ceduto dal cliente e veicolo ceduto dall'impresa | Blocco finché non sono create due gambe collegate ai rispettivi veicoli e documenti; non usare un saldo netto |
| Acconti/anticipi TD02/TD03 | Momento impositivo e collegamento alla fattura finale possono generare doppio conteggio | Blocco fino a flusso dedicato per allocazione, storno e riconciliazione dell'acconto |

## 5. Formula e riconciliazioni

Per il metodo globale dei veicoli usati, il prospetto di periodo parte dal totale dei prezzi di vendita dei beni ammissibili e sottrae i prezzi di acquisto, aumentati delle spese di riparazione e delle spese accessorie fiscalmente inerenti alla fase di acquisto/riattazione:

**Margine lordo globale = vendite ammissibili lorde − acquisti ammissibili lordi − riparazioni ammesse lorde − accessorie di acquisto ammesse lorde.**

Se gli acquisti superano le vendite, l'eccedenza è riportata al periodo successivo. Se il margine è positivo, l'IVA è scorporata dal margine lordo con l'aliquota propria. La formula matematica di scorporo per un'unica aliquota è IVA = margine lordo × aliquota / (100 + aliquota); imponibile = margine lordo − IVA.

**Ripartizione per aliquota:** la disciplina nazionale di registrazione del metodo globale (art. 38, comma 4, D.L. 41/1995; dal 2027 art. 145, comma 4, D.Lgs. 10/2026) prevede che, in presenza di beni soggetti ad aliquote diverse, gli imponibili da assoggettare alle singole aliquote siano determinati in base al rapporto tra i corrispettivi soggetti alla stessa aliquota e il totale dei corrispettivi del periodo. La ripartizione proporzionale del margine positivo per corrispettivi di vendita per aliquota implementata nel simulatore è quindi coerente con questa regola di riparto, fermo il controllo del commercialista sul perimetro dei beni e sui dati di periodo. Non va sostituita con una ripartizione arbitraria degli acquisti per aliquota.

**Arrotondamenti:** conservare i valori XML originali; calcolare l'imposta teorica per riga a 2 decimali, confrontare con imposta XML, mostrare differenza; non correggere l'XML; differenze oltre la tolleranza bloccano. L'eventuale residuo di arrotondamento tra bucket va assorbito in modo deterministico e tracciato, non duplicato. SpeseAccessorie e Arrotondamento sono conservati come campi XML ma non sommati di nuovo all'ImponibileImporto.

**Note:** il segno deve derivare dal tipo documento e dal collegamento alla fattura originaria, non dal segno digitato isolatamente. La nota credito riduce la componente originaria; la nota debito la aumenta. Evitare di applicare sia il segno XML negativo sia il segno documento negativo una seconda volta.

## 6. Detraibilità, doppio conteggio e pro-rata

L'art. 36, comma 4, esclude la detrazione dell'IVA relativa all'acquisto/importazione del bene in margine e alle prestazioni di riparazione o accessorie riferibili al bene. Queste spese entrano al lordo nel costo. Le spese generali non riferibili ai singoli beni restano fuori dal pool e seguono le regole ordinarie; la detrazione dipende da inerenza, limiti oggettivi (tra cui art. 19-bis.1 DPR 633/1972 per autoveicoli) e, se applicabile, pro-rata. L'XML da solo non contiene tutte le informazioni necessarie per determinare la detraibilità.

Blocchi obbligatori:
- mai conteggiare IVA a credito su acquisto veicolo, riparazione o accessoria classificati come inerenti a un bene nel margine;
- mai sommare due volte spese accessorie o arrotondamento già inclusi nell'imponibile XML;
- non trattare un costo di vendita come costo di acquisizione/riattazione;
- non sommare reverse charge sia come IVA ordinaria sia come IVA di margine;
- non applicare contemporaneamente credito da registro e costo lordo per la stessa IVA;
- non presumere detraibilità 100%: chiedere percentuale e motivazione; se pro-rata o limite auto non è noto, bloccare il saldo;
- non generare saldo/F24 con note senza documento origine, acconti non allocati, permute non separate o operazioni UE/extra-UE non risolte.

## 7. Stati, audit e UX richiesti

- N5_PROPOSTO: suggerimento automatico; non è conferma fiscale.
- SCELTA_SIMONE_RICHIESTA: tutte le aliquote positive e le Nature diverse da N5.
- MARGINE_GLOBALE_SCELTO / ORDINARIO_SCELTO: scelta manuale con motivo, documento/veicolo e riferimenti probatori.
- BLOCCATO_NORMA / BLOCCATO_DOCUMENTI / BLOCCATO_PERIODO: non alimenta anteprima completa né registri.
- Audit: utente, timestamp, documento/riga, XML originale, scelta precedente/nuova, aliquota, imponibile/imposta, detraibilità, motivo e riferimenti.
- Periodo chiuso: nessuna modifica; rettifica solo con documento e periodo aperto, tramite storno/riapertura controllata.
- Pulizia collaudi: archiviazione soft solo per documenti con numero o descrizione che iniziano esattamente con TEST-; blocco se esistono registrazioni IVA o operazioni margine attive; motivo e audit obbligatori. F24 e operazioni margine di test si annullano/stornano con modale in-app, mai con eliminazione.
- Conferma massiva limitata a N5 coerenti e già corredati di veicolo e aliquota; batch piccolo, idempotente. Nessuna massiva per aliquote ordinarie o Natura diversa da N5.
- L'anteprima dry-run non crea registrazioni, bozze, liquidazioni o F24. Una liquidazione precedente in bozza deve essere mostrata e gestita esplicitamente, mai ignorata o sovrascritta.

## 8. Ipotesi da confermare con il commercialista

1. Prova e requisiti per ogni singolo veicolo, soprattutto acquisti da società di leasing/noleggio, imprese con IVA detratta in misura limitata, acquisti UE, franchigia e veicoli importati.
2. Decorrenza e validità dell'opzione per il metodo globale e corretto trattamento di ogni categoria di veicolo.
3. Bucket per aliquota e metodo di attribuzione di acquisti, riparazioni e riporti negativi.
4. Classificazione di spese accessorie, garanzie, passaggio di proprietà, trasporto, commissioni e costi di vendita.
5. Trattamento di permute, acconti, note, esportazioni, reverse charge, acquisti intra-UE/extra-UE e mezzi di trasporto nuovi.
6. Detraibilità delle spese generali, limitazioni art. 19-bis.1 e pro-rata.
7. Regole applicabili dal 1° gennaio 2027 con il Testo unico IVA.

## 9. Fonti e aggiornamento

La classificazione N5 e dei codici Natura è basata sulla Guida Agenzia Entrate FE v. 1.9 (05/03/2024). L'ammissibilità del regime è basata sull'art. 36 D.L. 41/1995 vigente al 26/12/2026 e sugli artt. 314, 315, 318 Direttiva 2006/112/CE. La circolare 177/1995 è rilevante per la distinzione tra costi specificamente inerenti al bene e spese generali. Ogni aggiornamento normativo, in particolare dal 2027, richiede una nuova versione delle regole.
