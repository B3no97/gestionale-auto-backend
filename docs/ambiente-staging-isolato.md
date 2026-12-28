# VECTO isolated staging environment

This branch is deliberately not merged to `main`. No Render service, database, bucket, credential, or production record is created or modified by this change.

## Render service

Create a **new Web Service**, separate from production:
- Repository: `B3no97/gestionale-auto-backend`
- Branch: `staging` (after this PR is merged into staging)
- Runtime: Docker (repository `Dockerfile`)
- Build command: Dockerfile default (`./mvnw package -DskipTests` in the build stage)
- Start command: Dockerfile `ENTRYPOINT` (`java -jar app.jar`); no custom start command needed
- Set `SPRING_PROFILES_ACTIVE=staging`
- Health check path: `/api/auth/health`
- Keep auto-deploy enabled only for the new staging service.

Do not reuse the production Render service, environment group, database URL, storage keys, or deploy hook.

## Required Render environment variables (names only)

| Variable | Required | Notes |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | yes | exactly `staging` |
| `DATABASE_URL` | yes | JDBC MySQL URL for a dedicated staging DB |
| `DB_USERNAME` / `DB_PASSWORD` | yes | dedicated least-privilege DB user |
| `STAGING_DATABASE_MARKER` | yes | `VECTO_STAGING_ONLY` |
| `JWT_SECRET` | yes | base64, at least 32 cryptographically random bytes; never reuse production |
| `CORS_ALLOWED_ORIGINS` | yes | exact HTTPS origin `https://b3no97.github.io`; no wildcard |
| `SUPABASE_URL` / `SUPABASE_KEY` | yes | separate staging project credentials |
| `SUPABASE_BUCKET` | yes | separate staging image bucket, not `auto-images` |
| `SUPABASE_ADMIN_BUCKET` | yes | separate staging private document bucket, not `admin-documents` |
| `STAGING_STORAGE_MARKER` | yes | `VECTO_STAGING_ONLY` |
| `JWT_EXPIRATION` | no | default 86400000 ms |
| `BCRYPT_STRENGTH` | no | default 12 in staging profile |
| `R2_STORAGE_ENABLED` | no | default false; if true, set all R2 values below |
| `R2_ENDPOINT`, `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY` | conditional | staging-only R2 endpoint/key |
| `R2_IMAGES_BUCKET`, `R2_DOCUMENTS_BUCKET` | conditional | separate staging buckets |
| `R2_REGION` | no | default `auto` |
| `STAGING_SEED_ADMIN_ENABLED` | no | default false; set true only after isolated DB is ready |
| `STAGING_ADMIN_USERNAME`, `STAGING_ADMIN_EMAIL`, `STAGING_ADMIN_PASSWORD`, `STAGING_ADMIN_NAME` | conditional | required only when seed enabled; password minimum 16 chars |

The startup guard fails before Spring initializes the datasource if required values are missing, the DB/storage markers are wrong, a known production host/bucket is detected, JWT is weak, or CORS is wildcard/non-HTTPS. The staging seed is profile-scoped, disabled by default, idempotent by username, and never overwrites an existing user. Production startup rejects `STAGING_SEED_ADMIN_ENABLED=true`.

## TiDB setup for Muse

1. Create a **new TiDB cluster** dedicated to staging. Do not reuse the existing `gestionale-db` cluster.
2. Create a separate database/schema named `gestionale_auto` inside that new cluster (the current JPA model maps tables to this schema).
3. Create a dedicated DB user with access only to that staging schema; use a distinct password and grant only the privileges needed by the app's current Hibernate `ddl-auto=update` behaviour.
4. Put the new cluster's JDBC URL, username and password into the new Render service only. Verify its host is not the production cluster.
5. Create a separate Supabase project and separate image/admin buckets (required by the current application configuration). If R2 is enabled, also create separate R2 buckets and credentials. Do not copy production data or keys.
6. Only then enable the staging admin seed and provide its credentials as Render environment variables. Do not commit credentials.

## API verification after infrastructure exists

- `GET /api/auth/health` — lightweight process health.
- `GET /api/auth/version` — build/contract version.
- `GET /api/auth/login` — not a health probe; do not use.
- Verify frontend banner reports STAGING, backend version, and health UP.

The GitHub Pages runtime API URL is a public non-secret setting in `public/vecto-runtime-config.js`; Muse should set `apiUrl` to the new Render staging API base ending in `/api` once the service exists. Until then it is intentionally empty and the UI reports API NON CONFIGURATA.


PR staging validation: this document is maintained with the staging branch workflow so the complete Maven suite runs for staging-targeted pull requests.

CI verification branch created after the staging guard fixture correction; no runtime configuration changes.

CI verification for the isolated branch; no infrastructure or data operations are performed.
