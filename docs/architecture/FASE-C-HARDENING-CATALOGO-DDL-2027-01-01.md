# Fase C — hardening catalogo/DDL

## Implementato

- Rimosso `schema="gestionale_auto"` dalle 22 entità che lo dichiaravano nel branch.
- Le entità risolvono le tabelle nel catalogo corrente della connessione. Non è stato aggiunto alcun nome catalogo al codice.
- `application.properties` usa default `spring.jpa.hibernate.ddl-auto=none`; l'override preesistente `SPRING_JPA_HIBERNATE_DDL_AUTO` resta disponibile per `none`/ `validate`.
- `ApprovedSchemaMigration` è anche `HibernatePropertiesCustomizer`, così la sua inizializzazione è acquisita durante la costruzione dell'EntityManagerFactory e completa il DDL approvato prima del bootstrap Hibernate.
- Per H2 il runner seleziona lo schema `gestionale_auto` già configurato; se manca, fallisce senza creare o usare implicitamente PUBLIC. Le verifiche metadata sono filtrate sullo schema corrente.
- Configurazione H2 confinata a `src/test/resources/application.properties`; nessun profilo/configurazione di staging è stato aggiunto al prodotto.
- Test riflessivo che fallisce se un'entità JPA reintroduce uno schema esplicito.
- Test H2 sintetici con catalogo/database contenente trattini, seconda esecuzione idempotente e verifica delle FK additive B1-B4.

## Inventario

Il censimento completo, con tabella, colonne JPA, FK, repository/query, configurazioni e differenze schema/mapping, è in `DDL-AUDIT-LEGACY-2027-01-01.md`.

## Evidenza CI

- Backend CI push: 538 test, 0 failure/error/skipped, BUILD SUCCESS.
- Backend CI pull_request: 538 test, 0 failure/error/skipped, BUILD SUCCESS.
- Test dedicato `SchemaBootstrapOrderIntegrationTest`: `ddl-auto=validate` valida l'entity probe sulla tabella creata dal runner prima dell'EntityManagerFactory.

## Limiti non aggirabili

Non sono stati consultati TiDB/Render/Vercel né dati reali. Non è possibile certificare `ddl-auto=validate` senza un dump DDL/metadata aggiornato del catalogo reale; il default `none` impedisce invece a Hibernate di eseguire DDL autonomo. Il valore Render effettivo dell'override preesistente resta sconosciuto perché le variabili non sono state lette o modificate.

Reset fisico e autorizzazione admin invariati. Nessun nuovo schema, nessuna migrazione ulteriore, nessun intervento contabilità/PR #86, nessun merge o deploy.
