# Proposta schema — partite, movimenti finanziari e allocazioni

**Stato: proposta tecnica NON applicata. Non inserire il DDL in una directory eseguita automaticamente.**

## Dominio

- `PartitaContabile`: scadenza per singola rata/documento, controparte, tipo cliente/fornitore, importo originario e stato aperto/parziale/chiuso/annullato.
- `MovimentoFinanziario`: incasso o pagamento registrato separatamente dalla contabilità generale, con importo, valuta, data, controparte e chiave idempotenza.
- `AllocazionePagamento`: relazione molti-a-molti tra movimenti e partite; consente pagamenti parziali, un movimento ripartito su più fatture e più allocazioni auditabili anche verso la stessa partita.

## Invarianti applicate dal service proposto

- Incasso solo su partita cliente; pagamento solo su partita fornitore.
- Controparte e valuta devono coincidere.
- Importi positivi con due decimali al massimo.
- Allocazione non superiore al movimento disponibile né al residuo della partita.
- Lock pessimista su movimento e partita e versione ottimistica sulle entità.
- Chiave idempotenza univoca; retry identico restituisce l'allocazione esistente.
- Il movimento finanziario non crea né contabilizza automaticamente una prima nota. Riconciliazione e contabilizzazione restano azioni distinte.

## Limiti della proposta

La prima versione collega una partita a un documento e gestisce allocazioni, ma non comprende ancora estratti conto, commissioni, valute multiple, insoluti, note credito/debito, rateizzazione automatica, storni/reversal di movimenti, riconciliazione bancaria o audit append-only completo. Questi aspetti richiedono decisioni funzionali prima di un rilascio.

## Gate obbligatorio

Le classi JPA sono presenti soltanto nel branch della PR non mergiata; la proposta SQL è sotto `docs/schema-proposals`, fuori da ogni directory automatica. Il progetto usa attualmente `ddl-auto=update` in alcuni ambienti: **non fare merge di queste entità su main e non deployarle su Render** finché Simone non autorizza esplicitamente la modifica schema e non viene definita una strategia di migrazione controllata. Nessun accesso TiDB e nessuna migrazione di produzione.
