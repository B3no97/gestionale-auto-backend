# Runbook migrazione oggetti Supabase Storage -> Cloudflare R2

## Sicurezza e perimetro

Lo script scripts/migrate_supabase_to_r2.py non si collega al database e non aggiorna record. Elenca ricorsivamente gli oggetti dei bucket Supabase configurati, li copia in R2 con la stessa object key, rilegge ogni oggetto da R2 e confronta dimensione e SHA-256 calcolato sui byte effettivi. Produce un report JSON con mapping vecchio/nuovo.

La modalità predefinita è dry-run locale: nessuna richiesta di rete e nessuna lettura/scrittura storage. Per eseguire una migrazione reale è obbligatorio passare --apply. Questa PR non esegue --apply.

Lo script non elimina, sovrascrive o modifica oggetti Supabase. Se in R2 esiste già una key con dimensione/hash diversi, si ferma su quell'oggetto e lo segnala senza sovrascriverlo. Gli oggetti già presenti con hash uguale sono verificati e contati come già presenti.

## Dipendenze e variabili

Installare la dipendenza locale con:
python -m pip install -r scripts/requirements-storage-migration.txt

Variabili richieste esclusivamente nell'ambiente temporaneo e autorizzato:
- SUPABASE_URL
- SUPABASE_KEY
- SUPABASE_BUCKET (opzionale, default auto-images)
- SUPABASE_ADMIN_BUCKET (opzionale, default admin-documents)
- R2_ENDPOINT
- R2_REGION (opzionale, default auto)
- R2_ACCESS_KEY_ID
- R2_SECRET_ACCESS_KEY
- R2_IMAGES_BUCKET (opzionale, default auto-images)
- R2_DOCUMENTS_BUCKET (opzionale, default admin-documents)
- R2_PUBLIC_BASE_URL

Le chiavi devono avere privilegi minimi e non devono essere salvate in file, report o log. Non usare credenziali reali durante sviluppo e CI.

## Dry-run e migrazione

Anteprima senza rete:
python scripts/migrate_supabase_to_r2.py

Dopo autorizzazione esplicita, in ambiente controllato:
python scripts/migrate_supabase_to_r2.py --apply --report r2-storage-migration-report.json

Per un test limitato su un bucket sintetico/di prova:
python scripts/migrate_supabase_to_r2.py --apply --bucket images --limit 3 --report r2-storage-smoke-report.json

Il limite è per ciascun bucket selezionato. Il comando --apply effettua GET dagli oggetti sorgente, PUT verso R2 e GET di verifica da R2. Non esegue query DB.

## Criteri di accettazione

Per ciascun bucket:
- listed = uploaded + alreadyPresent + failed
- verified = uploaded + alreadyPresent
- failed = 0
- ogni oggetto verificato ha dimensione e SHA-256 identici tra sorgente e destinazione
- nessun oggetto sorgente viene cancellato
- mapping generato contiene vecchio riferimento e nuovo riferimento:
  - foto: URL pubblico Supabase -> URL su R2_PUBLIC_BASE_URL
  - documento: percorso Supabase -> prefisso r2: + stessa key

Il report contiene conteggi aggregati e mapping per oggetto. Va conservato come evidenza di migrazione e confrontato con un inventario indipendente prima di aggiornare qualsiasi riferimento DB.\n\nPer il controllo successivo degli orfani, scripts/report_foto_orfane.py supporta entrambi i provider: con un file URL esportato manualmente dal DB usare il default Supabase oppure --provider r2. La modalità R2 usa ListObjectsV2 in sola lettura. Lo script non interroga il DB e non cancella oggetti.

## Cutover e rollback

1. Prima migrare e verificare tutti gli oggetti, senza aggiornare DB.
2. Verificare che ogni URL foto salvato abbia una corrispondenza nel mapping e che ogni allegato privato abbia la key corrispondente.
3. Il cutover dei riferimenti DB è un'attività separata, non implementata da questo script e non autorizzata qui.
4. Eseguire test funzionali su upload, download, delete, sito SSR, galleria e allegati.
5. Mantenere Supabase intatto per tutto il periodo di osservazione.
6. Rollback: ripristinare il provider applicativo Supabase e i riferimenti precedenti. Non cancellare oggetti R2 né Supabase.

La dismissione Supabase è ammessa solo dopo inventario completo a zero riferimenti, verifica dei backup e approvazione separata.
