#!/usr/bin/env bash
set -euo pipefail

: "${MINIO_ALIAS:=vecto-staging}"
: "${MINIO_ENDPOINT:?Set MINIO_ENDPOINT to the VM-local MinIO endpoint}"
: "${MINIO_ACCESS_KEY:?Set MINIO_ACCESS_KEY in the VM secret manager}"
: "${MINIO_SECRET_KEY:?Set MINIO_SECRET_KEY in the VM secret manager}"
: "${R2_IMAGES_BUCKET:=vecto-staging-images}"
: "${R2_DOCUMENTS_BUCKET:=vecto-staging-documents}"

mc alias set "$MINIO_ALIAS" "$MINIO_ENDPOINT" "$MINIO_ACCESS_KEY" "$MINIO_SECRET_KEY"
mc mb --ignore-existing "$MINIO_ALIAS/$R2_IMAGES_BUCKET"
mc mb --ignore-existing "$MINIO_ALIAS/$R2_DOCUMENTS_BUCKET"
# Public read is limited to staging vehicle images; administrative documents stay private.
mc anonymous set download "$MINIO_ALIAS/$R2_IMAGES_BUCKET"
