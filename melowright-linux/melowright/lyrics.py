import bisect, hashlib, json, os, re, urllib.parse, urllib.request

_API = "https://lrclib.net/api/"
_UA = {"User-Agent": "melowright/1.0"}
_DIR = os.path.expanduser("~/.cache/melowright/lyrics")
_LINE = re.compile(r"\[(\d+):(\d+(?:\.\d+)?)\]\s*(.*)")
_mem = {}


def parse(text):
    out = []
    for ln in (text or "").splitlines():
        m = _LINE.match(ln.strip())
        if m:
            out.append((int((int(m.group(1)) * 60 + float(m.group(2))) * 1000), m.group(3).strip()))
    out.sort(key=lambda x: x[0])
    return out


def _get(path, **q):
    url = _API + path + "?" + urllib.parse.urlencode(q)
    with urllib.request.urlopen(urllib.request.Request(url, headers=_UA), timeout=8) as r:
        return json.load(r)


def fetch(artist, title, duration_ms=0):
    r = fetch2(artist, title, duration_ms)
    return r if r is not None else []


def fetch2(artist, title, duration_ms=0):
    """None = ag/sunucu hatasi (sonuc bilinmiyor), [] = soz yok, liste = soz var."""
    key = hashlib.sha1(("%s|%s|%d" % (artist, title, duration_ms // 1000)).encode()).hexdigest()
    if key in _mem:
        return _mem[key]
    f = os.path.join(_DIR, key + ".json")
    try:
        lines = [tuple(x) for x in json.load(open(f))]
        _mem[key] = lines
        return lines
    except Exception:
        pass
    lines, ok = [], False
    try:
        d = _get("get", artist_name=artist, track_name=title, duration=duration_ms // 1000)
        lines, ok = parse(d.get("syncedLyrics")), True
    except urllib.error.HTTPError as e:
        ok = e.code == 404
        if ok:
            try:
                for d in _get("search", artist_name=artist, track_name=title):
                    lines = parse(d.get("syncedLyrics"))
                    if lines:
                        break
            except Exception:
                ok = False
    except Exception:
        ok = False
    if ok:
        _mem[key] = lines
        try:
            os.makedirs(_DIR, exist_ok=True)
            json.dump(lines, open(f, "w"))
        except Exception:
            pass
    return lines if ok else None


def line_at(lines, pos_ms, n=1):
    if not lines:
        return []
    i = bisect.bisect_right([t for t, _ in lines], pos_ms) - 1
    if i < 0:
        return [""] * 1 + ([lines[0][1]] if n > 1 else [])
    return [lines[j][1] for j in range(i, min(i + n, len(lines)))]
