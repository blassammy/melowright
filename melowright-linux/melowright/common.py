"""Ortak sabitler ve kucuk yardimcilar."""


# ---- Ayarlar (position / size) ----
BAR_WIDTH = 305
BAR_HEIGHT = 57
COMPACT_H = 44  # tek satir modunda yukseklik
ONELINE_CHARS = 56
SLIM_H = 32  # ince mod yuksekligi
MINI_W = 120  # mini mod genisligi
FADE_MS = 600  # album rengi gecis suresi
MARGIN_RIGHT = 10    # ekranın sağ kenarından uzaklık
MARGIN_BOTTOM = 40   # ekranın alt kenarından uzaklık (panelin hemen üstü)
POLL_MS = 1000
NEXT_EDGE = 6  # "sonraki" ikonunun merkezinden sag kenarina (px)
EDGE = 6  # kenardan tutup boyutlandirma bolgesi (px)
MAX_CHARS = 40  # en uzun yazi genisligi (karakter); asarsa ... ile kesilir
BUS_NAME = "org.mpris.MediaPlayer2.spotify"
OBJ_PATH = "/org/mpris/MediaPlayer2"
PLAYER_IFACE = "org.mpris.MediaPlayer2.Player"


def _last_path():
    import os
    d = os.path.expanduser("~/.config/melowright")
    os.makedirs(d, exist_ok=True)
    return os.path.join(d, "last_device.json")


def _save_last(v):
    import json
    try:
        json.dump(v, open(_last_path(), "w"))
    except Exception:
        pass


def _load_last():
    import json
    try:
        return json.load(open(_last_path()))
    except Exception:
        return None
