#!/usr/bin/env python3
"""Report in SOLA LETTURA delle foto orfane del bucket Supabase.

Non cancella e non modifica nulla. Confronta gli oggetti del bucket con gli URL usati dal gestionale.

Uso:
  1. Esporta dal database gli URL in uso (file di testo, un URL per riga):
       SELECT url_immagine FROM auto_vetrina_immagini
       UNION SELECT immagine_principale FROM auto_vetrina WHERE immagine_principale IS NOT NULL;
  2. Imposta le variabili d'ambiente SUPABASE_URL e SUPABASE_KEY (mai nel codice o in un commit).
  3. python3 report_foto_orfane.py urls_in_uso.txt [bucket] > report.csv
"""
import csv, json, os, sys, urllib.parse, urllib.request

def percorso_da_url(url, bucket):
    marker = f"/object/public/{bucket}/"
    if marker not in url:
        return None
    return urllib.parse.unquote(url.split(marker, 1)[1].split("?", 1)[0])

def elenca_bucket(base, chiave, bucket, prefisso=""):
    """Elenca ricorsivamente gli oggetti (percorso, byte)."""
    trovati, offset = [], 0
    while True:
        corpo = json.dumps({"prefix": prefisso, "limit": 100, "offset": offset}).encode()
        req = urllib.request.Request(f"{base}/storage/v1/object/list/{bucket}", data=corpo, method="POST",
            headers={"Authorization": f"Bearer {chiave}", "apikey": chiave, "Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=60) as r:
            voci = json.load(r)
        for v in voci:
            nome = f"{prefisso}{v['name']}"
            if v.get("id") is None:          # cartella
                trovati += elenca_bucket(base, chiave, bucket, nome + "/")
            else:
                trovati.append((nome, (v.get("metadata") or {}).get("size", 0)))
        if len(voci) < 100:
            return trovati
        offset += 100

def confronta(oggetti, urls, bucket):
    """Restituisce (orfani, referenziati_mancanti, url_esterni)."""
    in_uso, esterni = set(), []
    for u in urls:
        p = percorso_da_url(u, bucket)
        (in_uso.add(p) if p else esterni.append(u))
    nel_bucket = {p for p, _ in oggetti}
    orfani = sorted((p, s) for p, s in oggetti if p not in in_uso)
    mancanti = sorted(in_uso - nel_bucket)
    return orfani, mancanti, esterni

def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    bucket = sys.argv[2] if len(sys.argv) > 2 else "auto-images"
    base, chiave = os.environ["SUPABASE_URL"].rstrip("/"), os.environ["SUPABASE_KEY"]
    urls = [r.strip() for r in open(sys.argv[1], encoding="utf-8") if r.strip() and r.strip().lower() != "url_immagine"]
    oggetti = [(p, s) for p, s in elenca_bucket(base, chiave, bucket) if not p.endswith(".emptyFolderPlaceholder")]
    orfani, mancanti, esterni = confronta(oggetti, urls, bucket)
    w = csv.writer(sys.stdout); w.writerow(["tipo", "percorso", "byte"])
    for p, s in orfani: w.writerow(["ORFANA", p, s])
    for p in mancanti: w.writerow(["REFERENZIATA_MA_ASSENTE", p, ""])
    for u in esterni: w.writerow(["URL_ESTERNO", u, ""])
    print(f"# oggetti nel bucket: {len(oggetti)} | URL in uso: {len(urls)} | orfane: {len(orfani)} "
          f"({sum(s for _, s in orfani)/1048576:.1f} MB) | referenziate ma assenti: {len(mancanti)} | esterni: {len(esterni)}", file=sys.stderr)

if __name__ == "__main__":
    main()
