# Revisione IVA documenti — area staging

## Confine di sicurezza
Le conferme di questa funzionalità sono registrate esclusivamente nel JSON `admin_documenti.dati_estratti.revisioneIva`. Non creano `iva_registrazioni`, `iva_registrazioni_righe`, `operazioni_margine_iva`, liquidazioni o movimenti F24. Il registro IVA e le liquidazioni esistenti non leggono questo nodo JSON.

Nessuna nuova entità JPA o colonna viene introdotta: non è necessaria una migrazione e si evita di ampliare il rischio legato a `spring.jpa.hibernate.ddl-auto=update`.

## API
- `GET /api/iva/revisione/documenti?dal=...&al=...`: rianalizza gli snapshot documentali e mostra originali XML, imposta attesa, differenza, spese accessorie, arrotondamento e natura.
- `GET /api/iva/revisione/documenti/{id}`: dettaglio singolo.
- `PUT /api/iva/revisione/documenti/{id}/conferma`: salva la revisione staging; conserva il riepilogo XML originale e un evento audit con utente, data, prima/dopo.
- `POST /api/iva/revisione/conferma-massiva`: massimo 5 documenti per chiamata; consente solo vendite ordinarie con direzione certa e imposta XML coerente entro 0,02 euro. Gli altri casi restano da revisionare singolarmente.
- `POST /api/iva/revisione/documenti/{id}/riapri` e `/storna`: operazioni motivate e auditate; bloccate su periodi IVA o margine confermati.
- `GET /api/iva/revisione/anteprima-aggregata?dal=...&al=...&riportoNegativoIniziale=...`: prospetto non persistente, aggrega righe staging, applica segni note credito/debito, reverse charge e usa il simulatore stateless del margine globale con conti sintetici.

## Regole
- `SpeseAccessorie` e `Arrotondamento` vengono conservati e mostrati, ma non aggiunti nuovamente all'imponibile: le specifiche FatturaPA li descrivono come componenti già comprese in `ImponibileImporto`. Il simulatore usa quindi imponibile confermato + imposta senza doppio conteggio.
- Revisione e anteprima leggono i documenti in pagine da 5; la conferma massiva è anch'essa limitata a 5 documenti per chiamata.
- Le spese di riparazione/accessorie possono avere due effetti distinti: costo nel margine globale e trattamento IVA proprio (ordinario/detraibile, parzialmente detraibile, indetraibile, esente o reverse charge). La classificazione del costo non determina automaticamente la detraibilità.
- Detraibilità acquisti ordinari e reverse charge obbligatoria ed esplicita; non viene inferita.
- Reverse charge richiede aliquota di integrazione esplicita; la base e l'imposta attesa sono conservate.
- Operazioni margine richiedono classificazione coerente, collegamento veicolo e, per vendite, aliquota di ripartizione. Le note richiedono documento origine. Le spese ammesse richiedono tipo e flag esplicito.
- Il riporto negativo iniziale è obbligatorio per l'anteprima; non si assume zero.
- Se il simulatore margine è bloccato, saldo e F24 proposti sono nulli.
- La conferma massiva è limitata a 5 documenti e non è disponibile per acquisti, spese, margine, note o reverse charge.

## Passaggio successivo
Dopo la revisione e l'approvazione esplicita di Simone dell'anteprima aggregata, una fase distinta dovrà trasformare le conferme staging in registrazioni IVA e operazioni margine esistenti, con chiavi idempotenti e riconciliazione. Questo passaggio non è incluso né attivato qui.
