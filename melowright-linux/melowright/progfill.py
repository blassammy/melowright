"""Ilerlemeyi seridin arka planinda gosterir; Ctrl + tik/surukle ile sarar."""
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk, Gdk, GLib
from . import skins, theme

_cur = None
_prov = None
_css = None


def saved():
    v = skins.get_flag("fill_strength", 35)
    return (skins.get_flag("prog_mode", "fill"), v if isinstance(v, int) else 35)


def setup(bar):
    global _prov
    _prov = Gtk.CssProvider()
    Gtk.StyleContext.add_provider_for_screen(
        Gdk.Screen.get_default(), _prov, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 3)
    bar._fseek = bar._hl = False
    bar._body.connect("draw", _draw, bar)
    GLib.timeout_add(60, _watch, bar)
    GLib.timeout_add(33, _flow, bar)
    bar.progress.connect("value-changed", lambda *_: update(bar))
    bar.progress.get_adjustment().connect("changed", lambda *_: update(bar))
    bar.add_events(Gdk.EventMask.BUTTON_RELEASE_MASK)
    bar.connect("button-release-event", lambda _w, e: release(bar, e))
    apply(bar)


def apply(bar, vals=None):
    global _cur
    _cur = vals or saved()
    on = _cur[0] == "fill"
    ctx = bar._body.get_style_context()
    (ctx.add_class if on else ctx.remove_class)("fillprog")
    bar.progress.set_child_visible(not on)
    update(bar)


def update(bar):
    bar._body.queue_draw()


def _draw(body, cr, bar):
    """Dolguyu kendimiz cizeriz: uc kenar piksel altinda da yumusak ilerler."""
    if _cur is None or _cur[0] != "fill":
        return False
    adj = bar.progress.get_adjustment()
    up = adj.get_upper()
    frac = _pos(bar, adj) / up if bar.progress.get_sensitive() and up > 1 else 0
    w, h = body.get_allocated_width(), body.get_allocated_height()
    x = min(max(frac, 0), 1) * w
    ctx = body.get_style_context()
    rad = min(ctx.get_property("border-radius", ctx.get_state()), w / 2, h / 2)
    Gtk.render_background(ctx, cr, 0, 0, w, h)  # once arka plan, sonra dolgu
    Gtk.render_frame(ctx, cr, 0, 0, w, h)
    cr.save()
    cr.new_sub_path()
    for cx, cy, a in ((w - rad, rad, -0.5), (w - rad, h - rad, 0),
                      (rad, h - rad, 0.5), (rad, rad, 1)):
        cr.arc(cx, cy, rad, a * 3.14159265, (a + 0.5) * 3.14159265)
    cr.close_path()
    cr.clip()
    r, g, b = theme.rgb("progress_fill")
    hl = getattr(bar, "_hl", False)  # Ctrl basili: dolgu guclu, ucu cizgili
    cr.set_source_rgba(r, g, b, min(_cur[1] / 100.0 + (0.4 if hl else 0), 1))
    cr.rectangle(0, 0, x, h)
    cr.fill()
    if hl:
        kr, kg, kb = theme.rgb("knob")
        cr.set_source_rgba(kr, kg, kb, 0.12)
        cr.rectangle(x, 0, w - x, h)
        cr.fill()
        cr.set_source_rgb(kr, kg, kb)
        cr.rectangle(x, 0, w * 0.006, h)
        cr.fill()
    cr.restore()
    for child in body.get_children():  # yazi ve dugmeler dolgunun ustune
        body.propagate_draw(child, cr)
    return True


def _pos(bar, adj):
    """Iki sorgu arasinda konumu saate gore ilerletir (mikrosaniye)."""
    val, up, now = adj.get_value(), adj.get_upper(), GLib.get_monotonic_time()
    if val != getattr(bar, "_pv", None):
        bar._pv, bar._pt = val, now
    shown = val
    if getattr(bar, "_playing", False) and not getattr(bar, "_seeking", False):
        shown = min(val + min(now - bar._pt, 1500000), up)
        last, lup = getattr(bar, "_shown", (0, 0))
        if lup == up and 0 < last - shown < 1000000:  # kucuk geri sicramayi yut
            shown = last
    bar._shown = (shown, up)
    return shown


def _flow(bar):
    if not getattr(bar, "_playing", False):
        bar._pt = GLib.get_monotonic_time()
    elif bar.get_visible():
        update(bar)
    return True


def _watch(bar):
    """Fare barin ustundeyken Ctrl basiliysa yazi ve dugmeleri geri plana iter."""
    on = False
    win = bar.get_window()
    if win and bar.get_visible() and _cur[0] == "fill" and bar.progress.get_sensitive():
        pointer = Gdk.Display.get_default().get_default_seat().get_pointer()
        _w, x, y, mask = win.get_device_position(pointer)
        inside = 0 <= x < win.get_width() and 0 <= y < win.get_height()
        on = bar._fseek or bool(inside and mask & Gdk.ModifierType.CONTROL_MASK)
    if on != bar._hl:
        bar._hl = on
        for child in bar._body.get_children():
            child.set_opacity(0.2 if on else 1.0)
        update(bar)
    return True


def _drag_to(bar, event):
    x = bar._body.translate_coordinates(bar, 0, 0)[0]
    ox = bar.get_window().get_origin()[1]
    frac = (event.x_root - ox - x) / max(bar._body.get_allocated_width(), 1)
    bar.progress.set_value(min(max(frac, 0), 1) * bar.progress.get_adjustment().get_upper())


def press(bar, event):
    if not (_cur and _cur[0] == "fill" and event.button == 1
            and event.state & Gdk.ModifierType.CONTROL_MASK
            and bar.progress.get_sensitive()):
        return False
    bar._fseek = bar._seeking = True
    bar._press = None
    bar._mdrag = False
    _drag_to(bar, event)
    return True


def motion(bar, event):
    if not getattr(bar, "_fseek", False):
        return False
    if event.state & Gdk.ModifierType.BUTTON1_MASK:
        _drag_to(bar, event)
    else:
        bar._fseek = bar._seeking = False
    return True


def release(bar, event):
    if event.button != 1 or not getattr(bar, "_fseek", False):
        return False
    pos = int(bar.progress.get_value())
    bar._fseek = bar._seeking = False
    bar._seek_to(pos)
    return True
