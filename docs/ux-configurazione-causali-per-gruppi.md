# Configurazione causali per gruppi — anteprima non mutante

## Scopo
La schermata raggruppa i documenti attivi per tipo documento, direzione IVA e trattamento IVA. La direzione e il trattamento sono letti prioritariamente dalle registrazioni IVA persistite; in assenza di una registrazione sono accettati soltanto metadati esplicitamente confermati nello snapshot. Valori mancanti o multipli restano bloccati e non vengono inferiti.

## API
- GET /api/contabilita/causali/gruppi — read model aggregato con conteggi, totale aggregato, esempi minimizzati e causale univoca suggerita.
- POST /api/contabilita/causali/gruppi/anteprima — riceve chiave gruppo, causale ID e versione; ricalcola il gruppo e verifica versione, tipo documento, stato conto, movimentabilità, coerenza partitario/anagrafica, prima nota già collegata e importi mancanti.

La risposta espone conti/versi/fonti importo proposti, conteggi, esempi aggregati e impatti potenziali su prima nota, IVA e partitari. La quadratura Dare/Avere resta un controllo per singolo documento durante la futura generazione della bozza: il totale aggregato non viene usato come sostituto della quadratura individuale.

## Garanzie
- Entrambi gli endpoint sono read-only; non salvano causali, bozze, prime note o registrazioni IVA.
- Nessuna configurazione reale viene applicata dalla UX.
- L'autocontabilizzazione è sempre proposta disattivata.
- Nessun dato identificativo di controparte o documento è incluso negli esempi.
- La versione causale, il fingerprint dei documenti/classificazione IVA e il conteggio atteso sono confrontati per rilevare modifiche concorrenti; i gruppi vengono ricostruiti a ogni anteprima.
- I documenti con direzione/trattamento incerti, importi mancanti, prima nota già collegata o incompatibilità partitario sono bloccati.

## Procedura utente
1. Aprire Contabilità → Configura per gruppi.
2. Scegliere un gruppo e una causale compatibile.
3. Calcolare l'anteprima e verificare conteggi, conti, effetti e blocchi.
4. Modificare o rifiutare la proposta, oppure approvarla soltanto per la revisione.
5. L'approvazione mostrata nella UX non salva né applica la configurazione. Per la configurazione reale occorrerà un successivo comando esplicito di Simone, con audit e conferma dedicati.
