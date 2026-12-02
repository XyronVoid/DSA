#!/usr/bin/env python3
"""Downloads Teji's built-in content at build time (run by GitHub Actions):

  * fonts/      the app's fonts (Bricolage Grotesque, Figtree, JetBrains Mono) so text looks right offline
  * replay/     12 months of real 1-minute candles for six coins, used by Bar Replay

Every download is optional: if a site is unreachable the build still succeeds without that content.
Usage: python3 tools/fetch_content.py app/src/main/assets
"""
import hashlib
import io
import json
import os
import re
import sys
import urllib.request
import zipfile
from datetime import datetime, timezone

UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
FONT_CSS = ("https://fonts.googleapis.com/css2?family=Bricolage+Grotesque:opsz,wght@12..96,500;12..96,700;12..96,800"
            "&family=Figtree:wght@400;500;600;700;800&family=JetBrains+Mono:wght@400;500;600;700&display=swap")
COINS = ["BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "DOGEUSDT"]
MONTHS = 12


def get(url, timeout=90):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def fetch_fonts(assets):
    out = os.path.join(assets, "fonts")
    os.makedirs(out, exist_ok=True)
    css = get(FONT_CSS).decode("utf-8")
    urls = sorted(set(re.findall(r"url\((https://fonts\.gstatic\.com/[^)]+)\)", css)))
    for u in urls:
        name = hashlib.sha1(u.encode()).hexdigest()[:16] + "." + u.rsplit(".", 1)[-1]
        with open(os.path.join(out, name), "wb") as f:
            f.write(get(u))
        css = css.replace(u, "https://teji.app/fonts/" + name)
    with open(os.path.join(out, "fonts.css"), "w", encoding="utf-8") as f:
        f.write(css)
    print(f"fonts: {len(urls)} files")


def num(x):
    x = x.strip()
    if "." in x:
        x = x.rstrip("0").rstrip(".")
    return x or "0"


def compact(text):
    """Binance kline CSV -> 'base,<ms>' then 'minute,open,high,low,close,volume' rows."""
    rows = []
    for line in text.splitlines():
        p = line.split(",")
        if len(p) < 6 or not p[0].strip().isdigit():
            continue
        t = int(p[0])
        if t > 10 ** 14:        # spot data from 2025 on is in microseconds
            t //= 1000
        rows.append((t, p[1], p[2], p[3], p[4], p[5]))
    if not rows:
        return None
    rows.sort()
    base = rows[0][0]
    lines = [f"base,{base}"]
    for t, o, h, l, c, v in rows:
        vol = f"{float(v):.4f}".rstrip("0").rstrip(".") or "0"
        lines.append(f"{(t - base) // 60000},{num(o)},{num(h)},{num(l)},{num(c)},{vol}")
    return "\n".join(lines) + "\n"


def month_list(n):
    now = datetime.now(timezone.utc)
    y, m = now.year, now.month
    out = []
    for _ in range(n + 2):          # a couple extra in case the newest month isn't published yet
        m -= 1
        if m == 0:
            y, m = y - 1, 12
        out.append(f"{y:04d}-{m:02d}")
    return out


def fetch_replay(assets):
    root = os.path.join(assets, "replay")
    index = {"coins": {}, "built": datetime.now(timezone.utc).strftime("%Y-%m-%d")}
    for sym in COINS:
        got = []
        for ym in month_list(MONTHS):
            if len(got) >= MONTHS:
                break
            url = f"https://data.binance.vision/data/spot/monthly/klines/{sym}/1m/{sym}-1m-{ym}.zip"
            try:
                z = zipfile.ZipFile(io.BytesIO(get(url)))
                text = z.read(z.namelist()[0]).decode("utf-8")
                data = compact(text)
                if not data:
                    continue
                os.makedirs(os.path.join(root, sym), exist_ok=True)
                with open(os.path.join(root, sym, ym + ".csv"), "w") as f:
                    f.write(data)
                got.append(ym)
            except Exception as e:
                print(f"replay: skip {sym} {ym}: {e}")
        if got:
            index["coins"][sym] = sorted(got)
        print(f"replay: {sym} {len(got)} months")
    if index["coins"]:
        with open(os.path.join(root, "index.json"), "w") as f:
            json.dump(index, f)


def du(path):
    total = 0
    for d, _, files in os.walk(path):
        total += sum(os.path.getsize(os.path.join(d, x)) for x in files)
    return total


if __name__ == "__main__":
    assets = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets"
    for step in (fetch_fonts, fetch_replay):
        try:
            step(assets)
        except Exception as e:
            print(f"{step.__name__} failed: {e}")
    for sub in ("fonts", "replay"):
        p = os.path.join(assets, sub)
        if os.path.isdir(p):
            print(f"{sub}: {du(p) / 1e6:.1f} MB")
