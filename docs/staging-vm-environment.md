# VECTO backend staging VM

## Isolation contract

The `staging-vm` branch is based directly on backend `main`. Product controllers, services,
repositories, entities, API contracts, and production application entry points are inherited
unchanged. This overlay contains only the staging Spring profile, H2 runtime packaging,
fail-closed environment validation, opt-in synthetic admin seed, local MinIO initialization,
tests, and the staging JAR workflow.

## VM-only configuration

Muse must provision the isolated VM directory `/home/hatch/workspace/vecto-staging/data`
and a local MinIO service before starting the JAR. No VM is accessed by this workflow.

Required environment variables (values belong only in the VM secret manager):
- `SPRING_PROFILES_ACTIVE=staging`
- `DATABASE_URL=jdbc:h2:file:/home/hatch/workspace/vecto-staging/data/gestionale_auto;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_ON_EXIT=FALSE;AUTO_SERVER=FALSE;LOCK_TIMEOUT=10000`
- `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (base64, at least 32 random bytes)
- `CORS_ALLOWED_ORIGINS=https://b3no97.github.io`
- `STAGING_DATABASE_MARKER=VECTO_STAGING_ONLY`, `STAGING_STORAGE_MARKER=VECTO_STAGING_ONLY`
- `SUPABASE_URL=file:///home/hatch/workspace/vecto-staging/data/storage`, `SUPABASE_KEY` (dummy non-production value), `SUPABASE_BUCKET=vecto-staging-images`, `SUPABASE_ADMIN_BUCKET=vecto-staging-documents`
- `R2_STORAGE_ENABLED=true`, `R2_UPLOAD_ENABLED=true`, `R2_ENDPOINT` (VM-local MinIO URL), `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY`, `R2_IMAGES_BUCKET=vecto-staging-images`, `R2_DOCUMENTS_BUCKET=vecto-staging-documents`, `R2_PUBLIC_BASE_URL` (VM-reachable MinIO image bucket URL)

Create the two MinIO buckets using `scripts/staging-minio-init.sh`. The script makes only the
staging image bucket anonymously readable; the documents bucket remains private. Do not reuse
production R2 endpoints, keys, or bucket names. Enable `STAGING_SEED_ADMIN_ENABLED=true`
only when Muse intentionally supplies the synthetic admin username, email, full name, and a
strong staging-only password. Otherwise the seed is disabled.

The guard runs as a Spring `EnvironmentPostProcessor` before datasource initialization. It
rejects non-H2 URLs, memory databases, paths outside the fixed staging data directory, missing
isolation markers, production storage identifiers, wildcard/non-HTTPS CORS, weak JWT secrets,
and production seed activation.

## Build artifact

Pushes to `staging-vm` run the complete backend CI and `Build VECTO staging JAR`.
The latter runs `./mvnw -Pstaging clean verify`, verifies that the executable JAR contains
the H2 runtime driver, prints its SHA-256, and uploads a 14-day artifact. Muse performs VM
installation and startup separately; this workflow never connects to the VM.
