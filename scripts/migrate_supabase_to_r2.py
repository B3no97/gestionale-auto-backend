#!/usr/bin/env python3
"""Manifest-free, read/verify-first migration of Supabase Storage objects to Cloudflare R2.

No database access is performed. The source Supabase buckets are never modified.
The default mode is a local dry run; network I/O and writes require --apply.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path
from typing import Any


PAGE_SIZE = 1000
APPLY_CONFIRMATION = "APPLY-R2-MIGRATION"
BUCKETS = {
    "images": ("auto-images", "auto-images"),
    "documents": ("admin-documents", "admin-documents"),
}


def validate_mode_and_confirmation(mode: str, confirmation: str = "") -> str:
    """Validate the selected operation; apply always requires the exact confirmation."""
    if mode not in ("dry_run", "apply"):
        raise ValueError("Unsupported migration mode")
    if mode == "apply" and confirmation != APPLY_CONFIRMATION:
        raise ValueError("Apply requires confirmation APPLY-R2-MIGRATION")
    if mode == "dry_run" and confirmation:
        raise ValueError("Confirmation must be empty for dry_run")
    return mode


def validate_object_key(key: str) -> str:
    if not key or key.startswith("/") or "\x00" in key:
        raise ValueError("Invalid object key")
    parts = key.split("/")
    if any(part in ("", ".", "..") for part in parts):
        raise ValueError("Invalid object key")
    return key


def destination_reference(kind: str, key: str, public_base_url: str) -> str:
    validate_object_key(key)
    if kind == "images":
        if not public_base_url:
            raise ValueError("R2_PUBLIC_BASE_URL is required for image references")
        return public_base_url.rstrip("/") + "/" + key
    if kind == "documents":
        return "r2:" + key
    raise ValueError("Unsupported storage kind")


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def supabase_request(url: str, api_key: str, method: str = "GET", payload: dict | None = None):
    body = None if payload is None else json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(
        url,
        data=body,
        method=method,
        headers={
            "apikey": api_key,
            "Authorization": "Bearer " + api_key,
            "Content-Type": "application/json",
        },
    )
    try:
        return urllib.request.urlopen(request, timeout=90)
    except urllib.error.HTTPError as exc:
        # Do not echo response bodies: provider errors may contain account or object metadata.
        raise RuntimeError(f"Supabase Storage request failed with HTTP {exc.code}") from exc


def list_supabase_objects(supabase_url: str, api_key: str, bucket: str, limit: int | None = None) -> list[str]:
    """Recursively list all objects in a bucket, including objects not referenced by the DB."""
    result: list[str] = []

    def walk(prefix: str) -> None:
        offset = 0
        while True:
            endpoint = (
                supabase_url.rstrip("/")
                + "/storage/v1/object/list/"
                + urllib.parse.quote(bucket, safe="")
            )
            payload = {
                "prefix": prefix,
                "limit": PAGE_SIZE,
                "offset": offset,
                "sortBy": {"column": "name", "order": "asc"},
            }
            with supabase_request(endpoint, api_key, "POST", payload) as response:
                entries = json.loads(response.read().decode("utf-8"))
            if not isinstance(entries, list):
                raise RuntimeError("Unexpected Supabase Storage list response")

            for entry in entries:
                name = entry.get("name")
                if not name or "/" in name or name in (".", ".."):
                    continue
                key = prefix + name
                if entry.get("id") is None:
                    walk(key.rstrip("/") + "/")
                else:
                    result.append(validate_object_key(key))
                    if limit is not None and len(result) >= limit:
                        return
            if len(entries) < PAGE_SIZE or (limit is not None and len(result) >= limit):
                return
            offset += len(entries)

    walk("")
    return result


def download_supabase_object(supabase_url: str, api_key: str, bucket: str, key: str) -> tuple[bytes, str]:
    endpoint = (
        supabase_url.rstrip("/")
        + "/storage/v1/object/"
        + urllib.parse.quote(bucket, safe="")
        + "/"
        + urllib.parse.quote(validate_object_key(key), safe="/")
    )
    with supabase_request(endpoint, api_key) as response:
        return response.read(), response.headers.get("Content-Type", "application/octet-stream")


def create_r2_client():
    try:
        import boto3
        from botocore.config import Config
    except ImportError as exc:
        raise RuntimeError("Install scripts/requirements-storage-migration.txt before --apply") from exc

    return boto3.client(
        "s3",
        endpoint_url=os.environ["R2_ENDPOINT"],
        region_name=os.getenv("R2_REGION", "auto"),
        aws_access_key_id=os.environ["R2_ACCESS_KEY_ID"],
        aws_secret_access_key=os.environ["R2_SECRET_ACCESS_KEY"],
        config=Config(s3={"addressing_style": "path"}),
    )


def object_not_found(error: Exception) -> bool:
    response = getattr(error, "response", {})
    status = response.get("ResponseMetadata", {}).get("HTTPStatusCode")
    code = response.get("Error", {}).get("Code")
    return status == 404 or code in ("404", "NoSuchKey", "NotFound")


def read_r2_object(client, bucket: str, key: str) -> bytes:
    response = client.get_object(Bucket=bucket, Key=key)
    body = response["Body"]
    try:
        return body.read()
    finally:
        body.close()


def migrate_object(
    client,
    supabase_url: str,
    supabase_key: str,
    source_bucket: str,
    destination_bucket: str,
    key: str,
    public_base_url: str,
    kind: str,
) -> dict[str, Any]:
    source_bytes, content_type = download_supabase_object(supabase_url, supabase_key, source_bucket, key)
    source_hash = sha256_hex(source_bytes)
    status = "already-present"

    try:
        head = client.head_object(Bucket=destination_bucket, Key=key)
        exists = True
    except Exception as exc:
        if not object_not_found(exc):
            raise
        exists = False
        head = None

    if exists:
        if head.get("ContentLength") != len(source_bytes):
            raise RuntimeError("Destination object exists with a different size; overwrite refused")
        destination_bytes = read_r2_object(client, destination_bucket, key)
        if sha256_hex(destination_bytes) != source_hash:
            raise RuntimeError("Destination object exists with a different SHA-256; overwrite refused")
    else:
        client.put_object(
            Bucket=destination_bucket,
            Key=key,
            Body=source_bytes,
            ContentType=content_type,
            Metadata={"sha256": source_hash},
            **({"CacheControl": "public, max-age=31536000, immutable"} if kind == "images" else {}),
        )
        destination_bytes = read_r2_object(client, destination_bucket, key)
        if len(destination_bytes) != len(source_bytes) or sha256_hex(destination_bytes) != source_hash:
            raise RuntimeError("R2 read-back verification failed")
        status = "uploaded-and-verified"

    return {
        "kind": kind,
        "sourceBucket": source_bucket,
        "sourceKey": key,
        "destinationBucket": destination_bucket,
        "destinationKey": key,
        "sourceReference": (
            supabase_url.rstrip("/") + "/storage/v1/object/public/"
            + urllib.parse.quote(source_bucket, safe="") + "/"
            + urllib.parse.quote(key, safe="/")
            if kind == "images" else key
        ),
        "destinationReference": destination_reference(kind, key, public_base_url),
        "sizeBytes": len(source_bytes),
        "sha256": source_hash,
        "status": status,
    }


def required_environment() -> dict[str, str]:
    names = (
        "SUPABASE_URL", "SUPABASE_KEY", "R2_ENDPOINT",
        "R2_ACCESS_KEY_ID", "R2_SECRET_ACCESS_KEY", "R2_PUBLIC_BASE_URL",
    )
    missing = [name for name in names if not os.getenv(name)]
    if missing:
        raise RuntimeError("Missing required environment variables: " + ", ".join(missing))
    return {name: os.environ[name] for name in names}


def run(args: argparse.Namespace) -> int:
    mode = validate_mode_and_confirmation(args.mode, args.confirmation)
    if mode == "dry_run":
        print("DRY RUN: no network requests, no storage reads/writes, no database access.")
        print("Planned buckets: Supabase auto-images/admin-documents -> R2 auto-images/admin-documents.")
        print("Dry run is a local validation only; it does not enumerate remote objects.")
        return 0

    env = required_environment()
    supabase_url = env["SUPABASE_URL"]
    supabase_key = env["SUPABASE_KEY"]
    public_base_url = env["R2_PUBLIC_BASE_URL"]
    r2 = create_r2_client()

    selected = ("images", "documents") if args.bucket == "all" else (args.bucket,)
    buckets = []
    for kind in selected:
        source_default, destination_default = BUCKETS[kind]
        if kind == "images":
            source_bucket = os.getenv("SUPABASE_BUCKET", source_default)
            destination_bucket = os.getenv("R2_IMAGES_BUCKET", destination_default)
        else:
            source_bucket = os.getenv("SUPABASE_ADMIN_BUCKET", source_default)
            destination_bucket = os.getenv("R2_DOCUMENTS_BUCKET", destination_default)
        buckets.append((kind, source_bucket, destination_bucket))

    report: dict[str, Any] = {
        "startedAt": datetime.now(timezone.utc).isoformat(),
        "databaseAccess": False,
        "sourceDeletion": False,
        "buckets": [],
        "totals": {"listed": 0, "uploaded": 0, "alreadyPresent": 0, "verified": 0, "failed": 0, "bytes": 0},
        "objects": [],
    }

    for kind, source_bucket, destination_bucket in buckets:
        keys = list_supabase_objects(supabase_url, supabase_key, source_bucket, args.limit)
        bucket_result = {
            "kind": kind, "sourceBucket": source_bucket,
            "destinationBucket": destination_bucket, "listed": len(keys),
            "uploaded": 0, "alreadyPresent": 0, "verified": 0, "failed": 0, "bytes": 0,
        }
        report["totals"]["listed"] += len(keys)
        for key in keys:
            try:
                item = migrate_object(
                    r2, supabase_url, supabase_key, source_bucket,
                    destination_bucket, key, public_base_url, kind,
                )
                report["objects"].append(item)
                bucket_result["verified"] += 1
                report["totals"]["verified"] += 1
                bucket_result["bytes"] += item["sizeBytes"]
                report["totals"]["bytes"] += item["sizeBytes"]
                if item["status"] == "uploaded-and-verified":
                    bucket_result["uploaded"] += 1
                    report["totals"]["uploaded"] += 1
                else:
                    bucket_result["alreadyPresent"] += 1
                    report["totals"]["alreadyPresent"] += 1
            except Exception as exc:
                bucket_result["failed"] += 1
                report["totals"]["failed"] += 1
                report["objects"].append({
                    "kind": kind, "sourceBucket": source_bucket, "sourceKey": key,
                    "destinationBucket": destination_bucket, "status": "failed",
                    "errorType": type(exc).__name__,
                })
        report["buckets"].append(bucket_result)

    report["completedAt"] = datetime.now(timezone.utc).isoformat()
    report_path = Path(args.report)
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({"report": str(report_path), "totals": report["totals"]}, indent=2))
    return 2 if report["totals"]["failed"] else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=("dry_run", "apply"), default="dry_run")
    parser.add_argument("--confirmation", default="", help="must be APPLY-R2-MIGRATION when --mode=apply")
    parser.add_argument("--bucket", choices=("all", "images", "documents"), default="all")
    parser.add_argument("--limit", type=int, default=None, help="maximum objects per selected source bucket")
    parser.add_argument("--report", default="r2-storage-migration-report.json")
    args = parser.parse_args()
    if args.limit is not None and args.limit < 1:
        parser.error("--limit must be positive")
    try:
        return run(args)
    except Exception as exc:
        print(f"Migration stopped: {type(exc).__name__}: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
