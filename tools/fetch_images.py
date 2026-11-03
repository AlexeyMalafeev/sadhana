"""Download the chosen Wikimedia Commons photos into the app, with credits.

Usage: python tools/fetch_images.py tools/image_selection.json app/src/main/assets
Needs Pillow. Requests are serial and paced, as Wikimedia asks.

image_selection.json maps a pose id to {"file": "<Commons file name>", "note": "<optional>"}.
Writes assets/images/<id>.jpg (max 720 px wide) and assets/credits.json.
"""
import html, io, json, re, sys, time, urllib.parse, urllib.request
from pathlib import Path
from PIL import Image, ImageOps

UA = "SadhanaYogaApp/0.1 (personal non-commercial project)"
API = "https://commons.wikimedia.org/w/api.php"
_last = [0.0]


def fetch(url, gap=1.0):
    for _ in range(6):
        wait = gap - (time.time() - _last[0])
        if wait > 0:
            time.sleep(wait)
        _last[0] = time.time()
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=60) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code != 429:
                raise
            wait = int(e.headers.get("Retry-After") or 30)
            print(f"  throttled, waiting {wait} s", flush=True)
            time.sleep(wait)
    raise RuntimeError("gave up on " + url)


def trim(img, pad=12):
    """Crop away near-white margins (some photos come with wide white borders)."""
    gray = img.convert("L").point(lambda v: 255 if v < 235 else 0)
    box = gray.getbbox()
    if not box:
        return img
    l, t, r, b = box
    w, h = img.size
    if (r - l) * (b - t) > 0.92 * w * h:
        return img
    return img.crop((max(0, l - pad), max(0, t - pad), min(w, r + pad), min(h, b + pad)))


def plain(s):
    return html.unescape(re.sub(r"<[^>]+>", "", s or "")).strip() or "unknown"


def main(selection_path, assets):
    sel = json.loads(Path(selection_path).read_text())
    out = Path(assets) / "images"
    out.mkdir(parents=True, exist_ok=True)
    files = sorted({v["file"] for v in sel.values()})
    info = {}
    for i in range(0, len(files), 40):
        q = urllib.parse.urlencode({"action": "query", "prop": "imageinfo", "iiprop": "url|extmetadata", "iiurlwidth": 960,
                                    "titles": "|".join("File:" + f for f in files[i:i + 40]), "format": "json", "formatversion": 2})
        d = json.loads(fetch(API + "?" + q))
        norm = {n["to"]: n["from"] for n in d["query"].get("normalized", [])}
        for p in d["query"]["pages"]:
            if "imageinfo" in p:
                info[norm.get(p["title"], p["title"])[5:]] = p["imageinfo"][0]
    credits_path = Path(assets) / "credits.json"
    credits = json.loads(credits_path.read_text()) if credits_path.exists() else {}
    for pid, v in sorted(sel.items()):
        ii = info.get(v["file"])
        if not ii:
            print("missing on Commons:", pid, v["file"])
            continue
        m = ii.get("extmetadata", {})
        target = out / f"{pid}.jpg"
        if not target.exists():  # resumable: keep images from an earlier, interrupted run
            img = Image.open(io.BytesIO(fetch(ii["thumburl"], gap=3.0)))
            img = ImageOps.exif_transpose(img).convert("RGB")
            if v.get("mirror"):
                img = ImageOps.mirror(img)
            img = trim(img)
            img.thumbnail((720, 720))
            img.save(target, quality=82, optimize=True, progressive=True)
        credits[pid] = {"file": v["file"], "author": plain(m.get("Artist", {}).get("value")),
                        "license": plain(m.get("LicenseShortName", {}).get("value")), "url": ii["descriptionurl"],
                        "note": v.get("note", "")}
        credits_path.write_text(json.dumps(credits, ensure_ascii=False, indent=1))
        print("ok", pid, flush=True)


if __name__ == "__main__":
    main(*sys.argv[1:3])
