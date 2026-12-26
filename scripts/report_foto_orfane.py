#!/usr/bin/env python3
"""Report in SOLA LETTURA delle foto orfane in Supabase Storage o Cloudflare R2.

Il file URLs in ingresso deve contenere un URL per riga esportato manualmente dal DB.
Questo script non si collega al database e non cancella/modifica oggetti.

Esempi:
  python3 scripts/report_foto_orfane.py urls_in_uso.txt
  python3 scripts/report_foto_orfane.py urls_in_uso.txt --provider r2
"""
import argparse
import csv
import json
import os
import sys
import urllib.parse
import urllib.request


def percorso_da_url(url, bucket, provider="supabase", public_base=None):
    """Estrae la key da un URL pubblico del provider selezionato."""
    clean = url.split("?", 1)[0].split("#", 1)[0]
    if provider == "supabase":
        marker = f"/object/public/{bucket}/"
        if marker not in clean:
            return None
        return urllib.parse.unquote(clean.split(marker, 1)[1])
    if not public_base:
        return None
    prefix = public_base.rstrip("/") + "/"
    if not clean.startswith(prefix):
        return None
    return urllib.parse.unquote(clean[len(prefix):])


def elenca_bucket_supabase(base, chiave, bucket, prefisso=""):
    """Elenca ricorsivamente gli oggetti Supabase (percorso, byte)."""
    trovati, offset = [], 0
    while True:
        corpo = json.dumps({"prefix": prefisso, "limit": 100, "offset": offset}).encode()
        req = urllib.request.Request(
            f"{base}/storage/v1/object/list/{bucket}", data=corpo, method="POST",
            headers={"Authorization": f"Bearer {chiave}", "apikey": chiave, "Content-Type": "application/json"},
        )
        with urllib.request.urlopen(req, timeout=60) as response:
            voci = json.load(response)
        for voce in voci:
            nome = f"{prefisso}{voce['name']}"
            if voce.get("id") is None:
                trovati += elenca_bucket_supabase(base, chiave, bucket, nome + "/")
            else:
                trovati.append((nome, (voce.get("metadata") or {}).get("size", 0)))
        if len(voci) < 100:
            return trovati
        offset += 100


def elenca_bucket_r2(bucket):
    """Elenca ricorsivamente gli oggetti R2 usando ListObjectsV2 (sola lettura)."""
    try:
        import boto3
        from botocore.config import Config
    except ImportError as exc:
        raise RuntimeError("Installare scripts/requirements-storage-migration.txt per il provider R2") from exc
    client = boto3.client(
        "s3",
        endpoint_url=os.environ["R2_ENDPOINT"],
        region_name=os.getenv("R2_REGION", "auto"),
        aws_access_key_id=os.environ["R2_ACCESS_KEY_ID"],
        aws_secret_access_key=os.environ["R2_SECRET_ACCESS_KEY"],
        config=Config(s3={"addressing_style": "path"}),
    )
    oggetti = []
    paginator = client.get_paginator("list_objects_v2")
    for page in paginator.paginate(Bucket=bucket):
        for item in page.get("Contents", []):
            oggetti.append((item["Key"], item.get("Size", 0)))
    return oggetti


def confronta(oggetti, urls, bucket, provider="supabase", public_base=None):
    """Restituisce (orfani, referenziati_mancanti, url_esterni)."""
    in_uso, esterni = set(), []
    for url in urls:
        path = percorso_da_url(url, bucket, provider, public_base)
        (in_uso.add(path) if path else esterni.append(url))
    nel_bucket = {path for path, _ in oggetti}
    orfani = sorted((path, size) for path, size in oggetti if path not in in_uso)
    mancanti = sorted(in_uso - nel_bucket)
    return orfani, mancanti, esterni


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("urls_file", help="file esportato manualmente: un URL immagine per riga")
    parser.add_argument("bucket", nargs="?", help="bucket da controllare")
    parser.add_argument("--provider", choices=("supabase", "r2"), default="supabase")
    args = parser.parse_args()

    urls = [
        line.strip() for line in open(args.urls_file, encoding="utf-8")
        if line.strip() and line.strip().lower() != "url_immagine"
    ]
    if args.provider == "supabase":
        bucket = args.bucket or os.getenv("SUPABASE_BUCKET", "auto-images")
        base = os.environ["SUPABASE_URL"].rstrip("/")
        key = os.environ["SUPABASE_KEY"]
        oggetti = elenca_bucket_supabase(base, key, bucket)
        public_base = None
    else:
        bucket = args.bucket or os.getenv("R2_IMAGES_BUCKET", "auto-images")
        public_base = os.environ["R2_PUBLIC_BASE_URL"]
        oggetti = elenca_bucket_r2(bucket)

    oggetti = [(path, size) for path, size in oggetti if not path.endswith(".emptyFolderPlaceholder")]
    orfani, mancanti, esterni = confronta(oggetti, urls, bucket, args.provider, public_base)

    writer = csv.writer(sys.stdout)
    writer.writerow(["tipo", "percorso", "byte"])
    for path, size in orfani:
        writer.writerow(["ORFANA", path, size])
    for path in mancanti:
        writer.writerow(["REFERENZIATA_MA_ASSENTE", path, ""])
    for url in esterni:
        writer.writerow(["URL_ESTERNO", url, ""])
    print(
        f"# provider: {args.provider} | bucket: {bucket} | oggetti: {len(oggetti)} | URL in uso: {len(urls)} "
        f"| orfane: {len(orfani)} ({sum(size for _, size in orfani)/1048576:.1f} MB) "
        f"| referenziate ma assenti: {len(mancanti)} | esterni: {len(esterni)}",
        file=sys.stderr,
    )


if __name__ == "__main__":
    main()
