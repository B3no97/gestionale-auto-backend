# Storage R2: architettura e attivazione controllata

## Obiettivo

Introdurre Cloudflare R2 tramite API S3-compatible senza interrompere gli oggetti già presenti in Supabase Storage. L'attivazione resta disabilitata per default (R2_STORAGE_ENABLED=false); nessun bucket viene creato o modificato dal codice.

## Separazione dei bucket

- auto-images: oggetti pubblici delle foto annuncio, esposti esclusivamente tramite il dominio pubblico configurato in R2_PUBLIC_BASE_URL.
- admin-documents: documenti amministrativi privati; nessun dominio pubblico o accesso anonimo. I download R2 avvengono tramite URL presigned a breve durata oppure tramite il proxy autenticato esistente.

## Variabili server-side

| Variabile | Scopo |
|---|---|
| R2_STORAGE_ENABLED | abilita l'adapter R2 per lettura, download e cancellazione; default false |\n| R2_UPLOAD_ENABLED | abilita i nuovi upload su R2; default true quando l'adapter è abilitato |
| R2_ENDPOINT | endpoint S3 dell'account R2 |
| R2_REGION | regione S3, normalmente auto |
| R2_ACCESS_KEY_ID | access key dedicata con permessi minimi |
| R2_SECRET_ACCESS_KEY | secret key dedicata |
| R2_IMAGES_BUCKET | bucket foto pubblico, default auto-images |
| R2_DOCUMENTS_BUCKET | bucket documenti privato, default admin-documents |
| R2_PUBLIC_BASE_URL | dominio HTTPS pubblico associato al bucket foto |
| R2_PRESIGNED_URL_TTL_SECONDS | durata URL privati, default 300 secondi, massimo applicativo 3600 |

Le credenziali devono essere configurate esclusivamente nel runtime backend. Non inserirle in Angular, repository, build arguments o file environment frontend.

Le variabili Supabase (SUPABASE_URL, SUPABASE_KEY, SUPABASE_BUCKET, SUPABASE_ADMIN_BUCKET) restano necessarie durante la compatibilità: i record foto esistenti contengono URL Supabase e i percorsi allegati senza prefisso r2: continuano a identificare oggetti Supabase.

## Formato dei riferimenti

- Nuove foto: URL assoluto sul dominio R2_PUBLIC_BASE_URL, con key auto-vetrina/{slug}/{timestamp}_{indice}.{ext}.
- Vecchie foto: URL Supabase esistente, mantenuto invariato e cancellabile dal vecchio adapter.
- Nuovi allegati: r2:amministrazione/{uuid}/{nome-file} nel campo percorso_storage.
- Vecchi allegati: percorso Supabase storico senza prefisso, invariato.

Il prefisso r2: è un discriminatore applicativo, non una URL. Non richiede una modifica dello schema DB. Non riscrivere URL o percorsi già salvati durante il cutover applicativo.

## Sicurezza e comportamento

- Il bucket documenti deve restare privato. Non associare un dominio pubblico e non abilitare accesso anonimo.
- Le URL presigned sono bearer URL: chiunque le possieda può scaricare il file fino alla scadenza. Non inserirle nel DB, nei log o in cache condivise.
- Il download autenticato esistente resta disponibile per gli allegati Supabase legacy. Per gli allegati R2 è disponibile anche l'endpoint autenticato /api/amministrazione/allegati/{id}/download-url.
- Non esporre access key o secret key al browser.
- R2 non implementa il servizio di image transformation Supabase. Il sito dovrà mantenere il trattamento URL legacy solo per gli host Supabase e non aggiungere query width, quality o resize agli URL R2.
- I nomi oggetto devono essere generati dal backend e validati per prefisso.

## Attivazione progressiva

1. Creare manualmente i due bucket R2 e assegnare permessi minimi: lettura/scrittura/eliminazione solo sui bucket previsti; il bucket documenti non pubblico.
2. Associare il dominio pubblico HTTPS solo al bucket immagini e verificare TLS/cache.
3. Configurare le variabili R2 nel solo runtime di test/staging. Lasciare R2_STORAGE_ENABLED=false finché i test S3-compatible non sono completati.
4. Abilitare R2 in ambiente di test, provare upload, lettura, cancellazione e presigned URL con dati sintetici.
5. Eseguire la migrazione manifest-driven e verificare conteggi, dimensioni e SHA-256 prima di modificare riferimenti applicativi.
6. Verificare tutte le URL immagini legacy e R2 sul sito, inclusi SSR, anteprime, galleria, lightbox e SEO.
7. Solo dopo un periodo di osservazione e un inventario a zero riferimenti Supabase, pianificare il cutover definitivo e la successiva dismissione.

## Rollback

Il rollback applicativo consiste nel riportare R2_STORAGE_ENABLED=false e ripristinare il rilascio backend precedente. Gli oggetti Supabase non vengono cancellati né sovrascritti; i record legacy continuano a puntare a Supabase. Gli oggetti già copiati su R2 restano intatti ma non vengono usati dal provider disabilitato. Non effettuare rollback cancellando bucket o oggetti.

## Limiti di questa PR

Questa PR introduce il provider e il routing duale, ma non crea bucket, non configura domini/policy Cloudflare, non migra oggetti, non aggiorna record esistenti e non dismette Supabase. La migrazione manifest/hash e la revisione frontend/sito sono PR separate. Nessun accesso a DB o storage reale è richiesto o incluso.
