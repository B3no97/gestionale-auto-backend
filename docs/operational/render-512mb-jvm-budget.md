# Render 512 MB: budget JVM e conferma massiva

## Diagnosi

L'evento segnalato è un OutOfMemoryError: Metaspace dopo 20/50 documenti. È prova dell'esaurimento del limite Metaspace del processo, non prova da sola di un classloader leak o di crescita per-documento. Non sono disponibili dump, NMT, log GC/metaspace o class-unload dell'istanza: la causa radice più precisa resta non determinata.

Fattori di rischio verificati:
- spring.main.lazy-initialization=true: bean e relative classi/proxy possono essere inizializzati al primo percorso che li usa, anche durante l'importazione.
- Stack applicativo con Spring Boot 3.5.7, Hibernate/JPA, Jackson, AWS SDK S3, PDFBox e Bouncy Castle; il tetto di 112 MiB è stretto per l'insieme.
- Il client inviava fino a 10 elementi per richiesta. Ogni elemento contiene un payload JSON; la conferma ricostruisce inoltre dal record il JSON completo, incluso xmlCompleto, per il documento corrente.
- Il servizio massivo non è transazionale. CodaImportazioniService.conferma è @Transactional e viene invocato una volta per elemento: il persistence context della singola conferma termina al ritorno del metodo. Non risulta un unico persistence context JPA che accumuli 50 entità nel ciclo.
- Gli esiti accumulati nel batch sono piccoli DTO/ID/messaggi; il codice non registra XML o payload completi nei log.

Non è dimostrata generazione di proxy/classi per ogni fattura. Non si introduce System.gc() e non si tenta di intercettare o nascondere OutOfMemoryError.

## Budget proposto

| Area | Prima | Dopo |
|---|---:|---:|
| Heap | 224 MiB | 192 MiB |
| Metaspace | 112 MiB | 160 MiB |
| Code cache | 24 MiB | 20 MiB |
| Direct memory | 16 MiB | 16 MiB |
| Totale dei quattro limiti | 376 MiB | 388 MiB |
| Margine aritmetico su 512 MiB | 136 MiB | 124 MiB |

Il margine di 124 MiB non è RAM garantita né misura RSS: copre thread stack, strutture native JVM/GC, librerie native, TLS, libc e overhead del processo. I massimi non corrispondono necessariamente a memoria residente tutta contemporaneamente.

Tomcat passa da 32 a 16 thread massimi, da 4 a 2 thread spare, connessioni da 64 a 32 e accept queue da 32 a 16. Hikari resta massimo 3/minimo 1. Stack thread resta 512 KiB. SerialGC resta selezionato; è esplicitato class unloading. I log GC/metaspace e class unloading sono abilitati senza loggare i contenuti dei documenti.

La lazy initialization viene disabilitata: il wiring dei bean/proxy deve avvenire in startup e un problema di inizializzazione deve emergere prima di ricevere batch. Non viene introdotto warm-up che contatti storage o database o esegua operazioni sui documenti.

## Conferma massiva

API e frontend sono allineati a massimo 5 elementi per richiesta. La selezione complessiva può restare di 50: viene suddivisa in 10 richieste sequenziali. Il backend rifiuta batch oltre 5. La ripartenza è idempotente: gli ID già in stato REGISTRATA vengono restituiti come GIA_REGISTRATO e non invocano di nuovo storage/acquisizione.

Non è aggiunto un EntityManager.clear() artificiale: il metodo transazionale per singolo documento chiude già il persistence context a ogni chiamata. Il test H2 dedicato disabilita la transazione di test esterna e verifica che la transazione sia attiva dentro ogni conferma e assente fra le richieste.

## Limiti di verifica

I test CI verificano il budget dichiarato, i limiti applicativi e il comportamento H2/idempotenza. La JVM CI non replica il cgroup Render da 512 MiB. Non è possibile derivare il picco RSS o il Metaspace effettivo di produzione da un test H2. Per una misura attendibile servirebbero NMT/classloader stats o metriche JVM sull'istanza e un test di carico sintetico sullo stesso piano; non sono stati eseguiti né accessi all'istanza né test sui dati reali.
