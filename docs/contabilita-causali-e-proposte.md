# Causali contabili e proposte da documento

## Scopo

Le causali contabili sono regole configurabili che traducono le informazioni di un documento amministrativo in una **bozza di prima nota**. Non contabilizzano automaticamente il documento: l'utente deve verificare la scrittura, correggere eventuali dati e confermarla tramite la procedura di contabilizzazione già esistente.

La causale è associata a un solo tipo di documento (FATTURA_ACQUISTO, FATTURA_VENDITA, NOTA_CREDITO, NOTA_DEBITO, ATTO_ACQUISTO, ecc.). Le righe definiscono conto, verso Dare/Avere, fonte dell'importo e l'eventuale collegamento con l'anagrafica del documento.

## Selezione automatica della causale

Una causale può essere associata a una controparte specifica oppure essere generica per il tipo di documento. Quando viene richiesta la proposta automatica, VECTO applica questa precedenza:

1. Causale specifica per la controparte già collegata al documento.
2. In assenza di una regola specifica, unica causale generica attiva per quel tipo documento.
3. Se non esiste una regola o ne esistono più di una allo stesso livello, il documento viene segnalato come eccezione. VECTO non sceglie arbitrariamente.

API aggiuntiva:
- POST /api/contabilita/documenti/{documentoId}/proposte-contabili/automatica

La risposta indica causale scelta, versione, confidenza di corrispondenza e motivazione. I valori 100 e 85 rappresentano rispettivamente una corrispondenza specifica esatta e una regola generica di fallback: non sono probabilità statistiche e non certificano la correttezza fiscale del documento.

La configurazione della causale specifica per controparte è un'attività una tantum. La regola viene riutilizzata per i documenti futuri della stessa controparte e tipologia. Il prossimo livello di automazione dovrà completare il riconoscimento automatico della controparte durante l'importazione, così da eliminare anche la selezione manuale dell'anagrafica.

## API

- GET /api/contabilita/causali: elenco delle causali.
- GET /api/contabilita/causali/{id}: dettaglio.
- POST /api/contabilita/causali: creazione.
- PUT /api/contabilita/causali/{id}: modifica e incremento della versione.
- POST /api/contabilita/documenti/{documentoId}/proposte-contabili: genera una bozza a partire dal documento e dalla causale indicata nel body (causaleId).

Le causali possono essere disattivate senza cancellare lo storico. Le versioni sono riportate nel riferimento della bozza generata.

## Fonti importo disponibili

- TOTALE_DOCUMENTO: totale del documento; in mancanza usa il totale rilevato nell'istantanea importata.
- TOTALE_DOCUMENTO_MENO_RITENUTE: totale documento meno le ritenute estratte.
- IMPONIBILE_DOCUMENTO: imponibile del documento oppure somma dei riepiloghi IVA.
- IMPOSTA_DOCUMENTO: imposta del documento oppure somma delle imposte nei riepiloghi IVA.
- RITENUTA_DOCUMENTO: ritenute presenti nei dati estratti.
- IMPORTO_ATTO: prezzo rilevato nell'atto PDF, con fallback al totale salvato nel documento.
- RIEPILOGO_IVA_IMPONIBILE: genera una riga contabile per ciascun riepilogo IVA con il relativo imponibile.
- RIEPILOGO_IVA_IMPOSTA: genera una riga contabile per ciascun riepilogo IVA con la relativa imposta.

Le fonti per riepilogo mantengono separate aliquote e nature nella descrizione delle righe. Gli importi con più di due decimali non sono arrotondati automaticamente: la proposta viene rifiutata e richiede una verifica.

## Controlli prima della generazione

La generazione viene rifiutata quando:
- la causale non è attiva o non corrisponde al tipo del documento;
- il documento è già collegato a una scrittura di prima nota;
- la data non ricade in un periodo contabile aperto;
- un conto della causale è disattivato o non movimentabile;
- manca una fonte importo richiesta;
- un conto clienti/fornitori non ha una controparte compatibile collegata al documento;
- la somma Dare non coincide con la somma Avere;
- non vengono generate almeno due righe con importo positivo.

Non viene creata alcuna riga di quadratura automatica e non viene salvata una bozza parziale.

La generazione è idempotente per documento e causale: le richieste ripetute restituiscono la bozza già creata, mentre una scrittura già contabilizzata, stornata o annullata non viene duplicata.

## Esempio di configurazione

Una causale richiede almeno due righe. Per esempio, una regola generica può usare una riga in Dare con fonte TOTALE_DOCUMENTO e una riga in Avere con la stessa fonte, ciascuna associata a un conto scelto dall'azienda. I codici dei conti non vengono predefiniti da VECTO: devono corrispondere al piano dei conti aziendale effettivamente adottato.

Per una fattura con ritenuta, la causale può distinguere il debito verso il fornitore (fonte TOTALE_DOCUMENTO_MENO_RITENUTE) dal debito per ritenute (fonte RITENUTA_DOCUMENTO). Gli importi e i conti devono comunque essere verificati in base alla natura dell'operazione.

## Regime del margine globale

Il motore non interpreta autonomamente il trattamento fiscale di una fattura o di un veicolo e non sostituisce il motore IVA. Le causali devono essere configurate in coerenza con il trattamento effettivamente verificato del documento. Le liquidazioni del margine globale continuano a essere calcolate dal modulo IVA dedicato; non deve essere configurata una normale IVA a debito per replicare l'IVA sul margine non esposta in fattura.

## Stato della registrazione

La proposta è sempre salvata con origine DOCUMENTO e stato BOZZA. Può essere modificata, annullata con motivazione oppure contabilizzata tramite le API già esistenti. Solo una scrittura contabilizzata entra nei mastri e nei bilanci.
