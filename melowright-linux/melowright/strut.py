"""Barlarin kapladigi alani panel gibi ayirir (_NET_WM_STRUT_PARTIAL)."""
import subprocess
import gi

gi.require_version("Gdk", "3.0")
gi.require_version("GdkX11", "3.0")
from gi.repository import Gdk, GdkX11
from .common import BAR_HEIGHT
from . import skins

NAME = "_NET_WM_STRUT_PARTIAL"


def on_top(key):
    return bool(skins.get_flag(key, True))


def reserve(key):
    """res_bar / res_lyrics; kayit yoksa eski "hep ustte" ayarini izler."""
    return bool(skins.get_flag(key, on_top("top_" + key[4:])))


def set_level(win, on):
    """on: hep ustte dock penceresi; degilse diger pencereler ustune gelebilir."""
    hint = Gdk.WindowTypeHint.DOCK if on else Gdk.WindowTypeHint.NORMAL
    win.set_keep_above(on)
    if win.get_type_hint() != hint:
        shown = win.get_visible()
        win.hide()
        win.set_type_hint(hint)
        if shown:
            win.show()


def update(bar):
    gw = bar.get_window()
    if not gw:
        return
    ptr = Gdk.Display.get_default().get_default_seat().get_pointer()
    if gw.get_device_position(ptr)[3] & Gdk.ModifierType.BUTTON1_MASK:
        return  # surukleme surerken pencereler ziplamasin
    v = [0] * 12
    if bar.get_visible() and not gw.get_state() & Gdk.WindowState.ICONIFIED:
        x, y, w = bar._geom()
        rects = [(x, y, w, bar.bar_h)] if reserve("res_bar") else []
        ly = getattr(bar, "lyrics", None)
        if ly and ly._geo and ly.cfg["show"] and not ly.cfg.get("inline") and reserve("res_lyrics"):
            rects.append(ly._geo)
        c = getattr(bar, "_ctrl", None)
        if c and c.get_visible() and reserve("res_bar"):
            rects.append(tuple(c.get_position()) + tuple(c.get_size()))
        mon = Gdk.Display.get_default().get_monitor_at_point(x + w // 2, y).get_geometry()
        s = bar.get_scale_factor()
        root_h = Gdk.get_default_root_window().get_height()
        limit = mon.height // 4  # ekran ortasinda yuzen bar yer ayirmaz
        low = [r for r in rects if mon.y + mon.height - r[1] <= limit]
        high = [r for r in rects if r[1] + r[3] - mon.y <= limit]
        for group, edge, start, size in (
                (low, 3, 10, lambda g: root_h - min(r[1] for r in g)),
                (high, 2, 8, lambda g: max(r[1] + r[3] for r in g))):
            if group:
                v[edge] = size(group) * s
                v[start] = max(min(r[0] for r in group), 0) * s
                v[start + 1] = max(r[0] + r[2] for r in group) * s - 1
    if v == getattr(bar, "_strut_val", None):
        return
    bar._strut_val = v
    subprocess.run(["xprop", "-id", hex(gw.get_xid()), "-f", NAME, "32c",
                    "-set", NAME, ", ".join(map(str, v))], check=False)
    subprocess.run(["xprop", "-id", hex(gw.get_xid()), "-f", "_NET_WM_STRUT", "32c",
                    "-set", "_NET_WM_STRUT", ", ".join(map(str, v[:4]))], check=False)
