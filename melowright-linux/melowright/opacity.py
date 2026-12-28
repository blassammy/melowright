"""Arka plan saydamligi (yuzde; 0 = dolu, 100 = tam saydam). Yazi ve dugmeler etkilenmez."""
from . import skins

_cur = None


def get(key):
    v = skins.get_flag(key, 0)
    return min(max(v, 0), 100) if isinstance(v, int) else 0


def saved():
    return (bool(skins.get_flag("bgtr_same", False)), get("bgtr_bar"), get("bgtr_lyrics"))


def alpha(kind):
    global _cur
    if _cur is None:
        _cur = saved()
    same, bar, lyr = _cur
    return 1 - (lyr if kind == "lyrics" and not same else bar) / 100


def apply(bar, vals=None):
    global _cur
    _cur = vals or saved()
    bar.apply_theme()
    ly = getattr(bar, "lyrics", None)
    if ly:
        ly.area.queue_draw()
