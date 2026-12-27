# Processo di validazione fiscale VECTO — analisi e automazione sicura

**Data:** 27 dicembre 2026  
**Ambito:** M&C Auto SNC — documenti, IVA, regime globale del margine e flussi amministrativi.  
**Natura:** specifica tecnico-tributaria da sottoporre al commercialista; non è parere fiscale né autorizzazione a validare documenti reali.

## 1. Regola di separazione

VECTO mantiene distinti: (1) dato documentale estratto e snapshot originale; (2) classificazione fiscale proposta; (3) classificazione confermata dall'operatore; (4) registrazione IVA validata; (5) registri IVA/margine; (6) liquidazione trimestrale in bozza e conferma; (7) F24 in bozza e validazione/pagamento; (8) prima nota e contabilizzazione.

La conferma classificazione non valida la registrazione IVA. La validazione della registrazione non conferma la liquidazione. La liquidazione non autorizza il pagamento F24 né la contabilizzazione. La gestione interna resta un quaderno autonomo e non alimenta contabilità o IVA.

## 2. Mappa degli stati e transizioni

| Fase | Stato | Transizione | Controlli/blocchi |
|---|---|---|---|
| Acquisizione | anteprima/coda | acquisisci file | formato, hash, XML sicuro, body unico, duplicato |
| Documento | BOZZA → REGISTRATO | conferma acquisizione documentale | controparte, direzione, numero/data/totali, allegato originale |
| Revisione IVA | DA_CONFERMARE | analisi e proposta | parser corrente, snapshot, quadratura, direzione, tipo, duplicati |
| Classificazione | PROPOSTA → CONFERMATA_STAGING | conferma classificazione motivata | una scelta per DatiRiepilogo, coerenza Natura/tipo/direzione, detraibilità esplicita |
| Registrazione IVA | DA_VERIFICARE → VALIDATA | validazione distinta | confronto XML/documento, righe complete, trattamento/aliquota, periodo aperto, idempotenza |
| Registri | righe validate | generazione registro ordinario/margine | inclusione unica, segni note, veicolo e origine |
| Liquidazione trimestrale | BOZZA → CONFERMATA | conferma separata | quadratura registri, riporto, trimestre completo, anomalie zero, periodo non già chiuso |
| F24 | BOZZA → VALIDATO/PAGATO | validazione e pagamento separati | saldo liquidazione confermata, scadenza, codice tributo, importo e quietanza |
| Prima nota | PROPOSTA/BOZZA → CONTABILIZZATA | contabilizzazione separata | partita doppia quadrata, conti/causali approvati, riconciliazione |

Le etichette CONFERMATA_STAGING, DA_CONFERMARE e STORNATA_STAGING descrivono la revisione nello snapshot amministrativo, non una registrazione IVA ufficiale. Le registrazioni persistenti hanno stati DA_VERIFICARE, VALIDATA, CONTABILIZZATA, STORNATA. I due insiemi non sono sinonimi.

## 3. Perché l'import resta in revisione

L'import dimostra che un file è stato letto e conservato, non che il documento sia fiscalmente riferibile all'impresa, che direzione e controparte siano certe, che righe e riepiloghi siano interpretati correttamente, che il margine sia applicabile a quel bene, che l'IVA sia detraibile e in quale misura, che note/acconti/permute/reverse/estero siano riconciliati o che il documento non sia già stato registrato/incluso in un periodo chiuso. L'import crea documento e proposta; non deve creare direttamente una registrazione IVA VALIDATA.

## 4. Conferma classificazione vs validazione registrazione

**Conferma classificazione:** accetta direzione, tipo operazione, trattamento per ciascun riepilogo/linea, veicolo, detraibilità e riferimenti probatori. Registra utente, data, versione regola, motivazione e valori prima/dopo. Resta nello spazio di revisione.

**Validazione registrazione IVA:** verifica che la bozza persistente sia coerente con classificazione confermata, documento e periodo; congela la registrazione e la rende disponibile ai registri. Deve essere una seconda azione con preview token e controlli server-side ripetuti. Non deve essere chiamata automaticamente dalla conferma classificazione.

## 5. Rianalisi parser e quadratura

La rianalisi usa solo lo snapshot XML originale, mai valori manualmente corretti come nuova fonte. Deve versionare parser e normalizzazioni; estrarre DatiRiepilogo e DettaglioLinee completi; preservare aliquota, Natura, imponibile, imposta, esigibilità, spese accessorie, arrotondamento, riferimento normativo, sconti/maggiorazioni e collegamento alle linee; confrontare imponibile/imposta/totale documento con tolleranze esplicite; esporre anomalie bloccanti e avvisi; mostrare anteprima aggregata prima/dopo per aliquota/Natura/esigibilità e conteggi distinti; essere idempotente e non duplicare righe/documenti/registrazioni. Snapshot stale, non rianalizzabile o con quadratura non provata non è eleggibile. Qualsiasi variazione di XML, parser, periodo, classificazione, regola, veicolo o stato invalida il token preview.

## 6. Classificazione proposta e certezza

La proposta è per riga/riepilogo e include motivazione e livello di certezza: direzione e controparte; tipo documento e collegamento note; aliquota/Natura/esigibilità/riferimento normativo; descrizione/codici articolo/targa/VIN/veicolo esistente; trattamento ordinario, esente, non imponibile, fuori campo, reverse, margine, spesa detraibile/indetraibile/parziale; provenienza e prove.

Livelli: DETERMINISTICO_DOCUMENTALE (fatti estratti e quadrati), PROPOSTA_CONDIZIONATA (serve prova), DA_DECIDERE (scelta fiscale), BLOCCATO (incoerenza). Confidenza parser non equivale a certezza giuridica. La detraibilità non si deduce da aliquota, descrizione o tipo fornitore.

## 7. Regime del margine: N5 e casi non-N5

### N5
N5 è un segnale documentale, non prova conclusiva: può riguardare fattispecie diverse dai veicoli. Massiva solo se tutte le righe sono N5, imposta zero, esigibilità immediata; la configurazione fiscale dell'impresa è CONFERMATA, metodo margine GLOBALE e valida alla data documento; documento/direzione/soggetto coerenti; bene usato identificato (VIN/targa) collegato a veicolo VECTO esistente; provenienza e mancata detrazione a monte documentate con riferimenti verificabili; esclusi agenzie viaggio/servizi, note non riconciliate, permute, acconti, reverse, export/import extra-UE; periodo aperto, snapshot corrente e nessun duplicato. Se veicolo/prova mancano o sono ambigui: eccezione umana; non si inventa né crea un veicolo per far passare la fattura.

### Non-N5: 22%, 10%, 4%, N1, N4 e altre Nature
Nessuna regola automatica attiva senza approvazione esplicita di Simone. Il motore può proporre regole candidate e mostrare impatto, ma la classificazione resta manuale fino ad approvazione. Regole approvate: versionate, audit, data inizio/fine validità, criteri non sovrapposti; zero o più match deterministici diventano eccezioni. La scelta margine/ordinario non è una libera opzione per fattura se il bene rientra nel metodo globale adottato.

## 8. Eccezioni e controlli umani

Coda filtrabile con codici: QUADRATURA, DIREZIONE, VEICOLO, PROVENIENZA, DETRAIBILITA, REVERSE_CHARGE, NOTE_CREDITO_DEBITO, PERMUTA, ACCONTO, UE_EXTRAUE, PERIODO_CHIUSO, DUPLICATO, TIPO_DOCUMENTO, NATURA_NON_COERENTE, ESIGIBILITA, REGOLA_ASSENTE, REGOLA_CONFLITTO.

Decisione umana: ammissibilità al margine senza prova deterministica; detraibilità e percentuali; inerenza spese; classificazione N4/N1/N2 e riferimenti normativi; reverse/estero; esportazioni; permute/acconti; note non riconciliate; eccezioni e rettifiche.

## 9. Massiva: contratto di sicurezza

Preview: documenti distinti e righe; gruppi imponibile/imposta per aliquota/Natura/trattamento; effetti registri e liquidazione solo stimati; esclusi con motivazione. Token legato a IDs ordinati/distinti, hash XML/snapshot e versione parser, versione classificazione/regola, veicolo/provenienza, periodo/stato apertura, conteggi/importi. Esecuzione: solo eleggibili; lock; ricalcolo controlli; rifiuto token stale; idempotenza per operazioneId; audit append-only; esito per documento. Preferire atomicità per batch: se un documento cambia dopo preview, nessun altro deve essere confermato. Rollback con eventi compensativi, mai cancellazione audit. Bloccare periodi con liquidazione confermata o contabilizzazione collegata.

## 10. Rischi fiscali

- Doppia detrazione: IVA acquisto registrata due volte o detratta anche quando il costo entra nel margine; unicità documento/riga e detraibilità esplicita.
- Doppia inclusione margine: stesso veicolo/costo due volte o nota senza segno/origine; chiave idempotente e legame veicolo-documento-operazione.
- Doppio conteggio acconti: acconto e fattura finale senza allocazione/storno.
- Permuta netta: compensare due cessioni autonome come saldo unico.
- Periodo chiuso: modifiche a registri liquidati; solo rettifica in periodo aperto o riapertura autorizzata auditata.
- N5 improprio: codice Natura confuso con presupposti sostanziali.
- Reverse/UE/extra-UE: debito/credito errati o costo incluso nel pool margine.
- Note credito/debito: segno o documento origine errato.
- Export: mancata esclusione/rettifica costo pool globale.
- Regole sovrapposte/obsolete: applicazione fuori validità.

## 11. Riferimenti temporali

Regole versionate per data operazione. Fino al 31/12/2026 quadro previgente art. 36 D.L. 41/1995. Dal 01/01/2027 usare Testo unico IVA (D.Lgs. 10/2026) e raccordo normativo previsto, senza riutilizzare riferimenti 2026. Decorrenze e riferimenti puntuali devono essere validati dal commercialista prima di attivare regole. Fonti ufficiali e raccordo sono in docs/analisi-tributaria-iva-veicoli-usati.md.

## 12. Stato implementativo e limiti

Il backend ora espone una valutazione conservativa per riga con codici eccezione e certezza, e l'anteprima massiva con gruppi per aliquota/Natura/trattamento. La massiva N5 richiede le attestazioni strutturate sopra elencate; non-N5 resta in eccezione perché non esistono ancora regole approvate. Il backend già dispone di parser FatturaPA che conserva xmlCompleto, DatiBeniServiziCompleti, DettaglioLinee e DatiRiepilogo; rianalisi snapshot v2 idempotente con confronto prima/dopo; quadratura; anteprima aggregata trimestrale; classificazione N5 separata dalle altre Nature; blocchi su reverse, N3/export, extra-UE, permute e acconti; controllo periodo chiuso; audit revisione.

Restano da completare prima dell'automazione massiva fiscale:
- il contratto massivo è ora una preview tokenizzata e un'esecuzione atomica di sola classificazione nello snapshot; non valida registrazioni IVA;
- prevalidazione N5 richiede ora tipologia cedente, attestazione di provenienza, attestazione di mancata detrazione e riferimento a prova, oltre a veicolo/motivo; il server verifica anche che la configurazione singleton sia CONFERMATA con metodo GLOBALE e valida alla data del documento; il riferimento è ancora un identificativo testuale e non una verifica automatica dell'allegato probatorio;
- manca registro persistente versionato di regole non-N5 con approvazione Simone, validità, preview impatto e conflitti;
- la coda eccezioni deve esporre codici strutturati e azioni guidate;
- la massiva di sola classificazione ha preview token SHA-256 legato agli snapshot, lock, preflight atomico e operazioneId idempotente; questi controlli non sono ancora il workflow di validazione delle registrazioni IVA persistenti. Per quest'ultimo restano necessari audit regola/versione, rollback compensativo e transazioni dedicate;

Fino al completamento e collaudo di questi punti, la massiva resta limitata a proposte/revisioni isolate e non deve alimentare registri, liquidazioni, F24 o prima nota.
