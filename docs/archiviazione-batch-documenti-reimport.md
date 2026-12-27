# Archiviazione logica batch e reimport ZIP

## Confini di sicurezza

Questa funzionalità non elimina fisicamente documenti, XML, PDF, allegati o oggetti storage. Non cancella scritture, registrazioni IVA, operazioni margine, eventi o anagrafiche. Le tabelle esistenti sono riutilizzate: nessuna colonna, tabella o migrazione viene introdotta.

L'archiviazione documentale è consentita soltanto a documenti collegati a una coda importazione persistente. I documenti TEST, i documenti senza un elemento di coda persistente collegato e quelli con collegamenti IVA/contabili attivi sono bloccati. Le righe storiche con coda ma senza batch ID sono selezionabili solo con avviso e richiedono verifica manuale di hash e percorso entry. Gli snapshot IVA con `revisioneIva.stato=CONFERMATA_STAGING` sono bloccati.

## Autorizzazione

Tutte le API preview/execute/restore richiedono `ROLE_USER`, coerentemente con le API amministrative già esistenti. Nel progetto non è presente un ruolo amministrativo separato `ROLE_ADMIN`; se si vuole limitare l'archiviazione a un sottoinsieme di utenti occorre introdurre prima una policy/ruolo dedicato e assegnazioni verificate. La frase di conferma non sostituisce l'autorizzazione.

## API documenti

- `POST /api/amministrazione/documenti/archiviazione/anteprima`
  - body: `{ "documentoIds": [..], "batchId": null }`
  - restituisce token, conteggi, totali, elementi inclusi/esclusi, blocchi, avvisi, queue IDs, hash, percorso ZIP e inventario dei collegamenti IVA/contabili/scadenze/storage/automazione.
- `POST /api/amministrazione/documenti/archiviazione/esegui`
  - body: `{ "documentoIds": [..], "batchId": null, "previewToken": "...", "motivo": "...", "operazioneId": "...", "conferma": "ARCHIVIA 50 DOCUMENTI" }`
  - token ricalcolato server-side; ogni documento ha transazione indipendente; risposta con esiti parziali.
- `POST /api/amministrazione/documenti/{id}/ripristina`
  - body: `{ "motivo": "..." }`
  - ripristino bloccato se esiste un duplicato attivo con lo stesso hash o un collegamento fiscale/contabile attivo.

## API coda errori

- `POST /api/amministrazione/importazioni/coda/archiviazione/anteprima`
- `POST /api/amministrazione/importazioni/coda/archiviazione/esegui`

Queste API accettano esclusivamente elementi `ERRORE` o `IGNORATA` senza `documentoId`. Non possono archiviare righe coda collegate a documenti; quelle seguono l'archiviazione documentale. Gli elementi errori sono archiviati separatamente e non entrano nei conteggi documenti.

## ZIP e deduplicazione

- `POST /api/amministrazione/importazioni/anteprima-zip-riepilogo` esegue un parsing senza scritture e restituisce hash archivio, XML trovati, metadati AdE ignorati, errori e anteprime.
- `POST /api/amministrazione/importazioni/acquisisci-zip` registra le entry. Le nuove entry persistono origine ZIP, hash archivio (batch ID) e percorso entry nel JSON della coda, senza nuova colonna.
- SHA-256 XML già presente in una coda `DA_REVISIONARE` o collegata a un documento attivo impedisce una nuova acquisizione duplicata.
- Se tutti i precedenti collegamenti allo stesso SHA sono archiviati, lo stesso XML può essere acquisito nuovamente e riceve un nuovo elemento coda.
- I metadati AdE vengono ignorati dal parser ZIP e conteggiati nell'anteprima; non sono documenti e non diventano fatture.

## Snapshot live di partenza (dichiarato dall'operatore)

- 54 documenti totali: 53 attivi (3 preesistenti + 50 acquisiti dal ZIP) e 1 TEST archiviato.
- 100 elementi coda: 50 registrati e 50 errori/metadati o residui.
- La PR non legge né modifica questi dati live. Il numero e la provenienza delle righe coda errore vanno verificati in preview prima di archiviare.

## Limite storico da non nascondere

Le righe coda create prima dell'introduzione dei metadati batch non hanno un batch ID ZIP persistito. Per queste righe la UI deve mostrare `IMPORTAZIONE_STORICA_NON_CLASSIFICATA`; non deve dedurre che siano ZIP dal solo nome file o dalla vicinanza temporale. Per il batch live preesistente, Muse deve selezionare manualmente i 50 documenti verificando gli ID, la coda collegata e gli hash mostrati; il server verifica soltanto gli ID selezionati e i loro collegamenti/stati. Se i metadati storici non contengono batch ID o percorso entry, il server non può inferire da solo quali 50 appartengano al vecchio ZIP: Muse deve confrontare ogni hash SHA-256 e nome/percorso entry con il manifest originale. I 3 preesistenti e il TEST archiviato devono apparire nell'elenco esclusi. Se la preview non mostra esattamente 50 archiviabili e zero blocchi, interrompere.

## Collegamenti controllati

- Snapshot IVA confermato, registrazione IVA non stornata, operazione margine non stornata, prima nota BOZZA/CONTABILIZZATA e automazione IN_CORSO/BOZZA_GENERATA/CONTABILIZZATA bloccano.
- Le scritture STORNATE/ANNULLATE restano nello storico e vengono segnalate.
- Allegati e file storage restano intatti.
- Una data scadenza documentale viene mostrata come avviso, non come residuo. In `main` non esiste ancora un registro persistente partite/pagamenti: non vengono inventati incassi, pagamenti o residui.
- L'uso anagrafica è riportato per altri documenti attivi. Non viene eliminata o archiviata automaticamente alcuna anagrafica; l'assenza di altri documenti non prova l'assenza di altri collegamenti contabili.

## Procedura operativa futura per Muse (non eseguita da questa PR)

1. Aprire Amministrazione → Documenti, vista Attivi.
2. Filtrare Origine importazione e stato coda registrata; selezionare soltanto le 50 fatture note del batch ZIP storico. Verificare che i 3 documenti preesistenti non siano selezionati e che il TEST archiviato sia escluso.
3. Richiedere l'anteprima server-side. Deve riportare 50 selezionati, 50 archiviabili, 0 bloccati; verificare i 50 ID, gli hash e, se presente, il percorso entry; controllare l'avviso di provenienza storica non classificata. Il server non certifica la corrispondenza col manifest ZIP originale quando i metadati batch mancano.
4. Se l'anteprima non è esatta, non procedere. Non usare "seleziona tutti filtrati" senza aver controllato gli ID.
5. Inserire motivo e frase `ARCHIVIA 50 DOCUMENTI`; inviare una sola volta. Conservare il riepilogo esiti.
6. Verificare che i 50 documenti passino ad ARCHIVIATO, le 50 righe coda collegate siano ARCHIVIATA, i 3 documenti preesistenti restino attivi, il TEST resti archiviato e gli allegati siano ancora scaricabili.
7. Archiviare separatamente eventuali elementi `ERRORE` con anteprima coda dedicata. Non includere metadati AdE già ignorati dal parser come documenti.
8. Selezionare lo ZIP originale e chiamare l'anteprima ZIP riepilogativa. Per il pacchetto atteso verificare 50 XML, 50 metadati ignorati e zero errori di parsing prima dell'acquisizione.
9. Solo dopo verifica, acquisire lo ZIP. La deduplicazione consente il reimport perché i vecchi documenti sono archiviati, ma impedisce duplicati se trova un documento attivo con lo stesso hash.
10. Dopo acquisizione, verificare 50 nuovi elementi coda `DA_REVISIONARE`, non 50 documenti già registrati: l'acquisizione ZIP non crea né conferma automaticamente i documenti.
11. Muse esamina le 50 anteprime e gli XML; soltanto dopo la verifica manuale può procedere con la normale conferma di importazione. Questa PR non esegue tale conferma.
12. Dopo la conferma manuale, verificare 50 nuovi documenti attivi, 50 vecchi documenti archiviati, i 3 preesistenti invariati, il TEST sempre archiviato e quadratura parser aggiornata.

Nessun passo di questa procedura è eseguito automaticamente dalla PR. Non è stato effettuato alcun accesso a TiDB o a dati live.
