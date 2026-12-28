"""Dugme boyutu, satir yukseklikleri ve dikey konum."""
from gi.repository import Gtk, Gdk, GLib
from . import theme, rows as layout, i18n

KEYS = ("btn_size", "text_h", "ctrl_h", "text_valign", "ctrl_valign")
AL = (Gtk.Align.START, Gtk.Align.CENTER, Gtk.Align.END)
BTNS = ("dev_btn", "heart_btn", "shuffle_btn", "prev_btn", "play_btn", "next_btn",
        "loop_btn", "plus_btn", "_vol_btn")
_css = None

i18n.STR["tr"].update(btn_size="Düğme boyutu (%)", text_h="Şarkı satırı yüksekliği (0 = oto)",
    ctrl_h="Düğme satırı yüksekliği (0 = oto)", text_valign="Şarkı adı dikey konumu",
    ctrl_valign="Düğme dikey konumu", v_0="Üst", v_1="Orta", v_2="Alt")
i18n.STR["en"].update(btn_size="Button size (%)", text_h="Song row height (0 = auto)",
    ctrl_h="Button row height (0 = auto)", text_valign="Song title vertical position",
    ctrl_valign="Button vertical position", v_0="Top", v_1="Middle", v_2="Bottom")


def val(k):
    return int(theme.current[k])


def custom(bar):
    if getattr(bar, "_mini", False):
        return False
    return bool(val("text_h") or (val("ctrl_h") and layout.get("layout") != "windows"))


def icon(btn):
    img = btn.get_image() or btn.get_child()
    if isinstance(img, Gtk.Image):
        img.set_pixel_size(round(16 * val("btn_size") / 100))


def apply(bar):
    global _css
    k = val("btn_size") / 100
    screen = Gdk.Screen.get_default()
    if _css:
        Gtk.StyleContext.remove_provider_for_screen(screen, _css)
    m = round((20 if bar._slim() else 26) * k)
    _css = Gtk.CssProvider()
    _css.load_from_data(("button.ctlbtn { min-width: %dpx; min-height: %dpx; padding: 0; }"
                         % (m, m)).encode())
    Gtk.StyleContext.add_provider_for_screen(screen, _css, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 3)
    split = layout.split(bar)
    ta, ca = AL[val("text_valign")], AL[val("ctrl_valign")]
    for name in BTNS:
        b = getattr(bar, name)
        b.get_style_context().add_class("ctlbtn")
        if hasattr(b, "area"):
            w = 22 if name == "dev_btn" else 18
            b.area.set_size_request(round(w * k), round(22 * k))
            b.area.queue_draw()
        else:
            icon(b)
        b.set_valign(ta if split and name == "dev_btn" else ca)
    bar.vol.set_valign(ca)
    bar.title.get_parent().set_valign(ta)
    box, row2 = bar._box, getattr(bar, "_row2", None)
    box.set_size_request(-1, -1)
    if row2:
        row2.set_size_request(-1, -1)
    if bar._mini:
        return
    th, ch = val("text_h"), val("ctrl_h")
    separate = layout.get("layout") == "windows"
    if not split:
        h = max(th, ch)
        if h:
            box.set_size_request(-1, h)
            box.set_margin_top(2)
            box.set_margin_bottom(8)
        return
    if th:
        box.set_size_request(-1, th)
        box.set_margin_top(2)
        box.set_margin_bottom(8 if separate else 0)
    if ch and row2:
        row2.set_size_request(-1, ch)
        row2.set_margin_top(0)
        row2.set_margin_bottom(0 if separate else 8)


def changed(bar):
    """Tema/ayar degisince, yalnizca bu degerler farkliysa yeniden yerlestirir."""
    now = tuple(val(x) for x in KEYS)
    if not hasattr(bar, "_full_widgets") or now == getattr(bar, "_sizes", None):
        return
    bar._sizes = now
    bar._apply_oneline()
    ctrl = getattr(bar, "_ctrl", None)
    if ctrl:
        ctrl.resize(1, 1)
        GLib.timeout_add(80, ctrl.follow)
    GLib.idle_add(bar._refit)


def rows(win, row):
    v = win._vals()
    for key, lo, hi in (("btn_size", 60, 250), ("text_h", 0, 100), ("ctrl_h", 0, 100)):
        sp = win.spins[key] = Gtk.SpinButton.new_with_range(lo, hi, 1)
        sp.set_value(v[key])
        sp.connect("value-changed", win._on_spin, key)
        row(0, key, sp)
    win.vcombos = {}
    for key in ("text_valign", "ctrl_valign"):
        cb = win.vcombos[key] = Gtk.ComboBoxText()
        cb.connect("changed", _pick, win, key)
        row(0, key, cb)


def _pick(cb, win, key):
    if win._loading or cb.get_active_id() is None:
        return
    win.ov[key] = int(cb.get_active_id())
    win._preview()


def retr(win):
    old, win._loading = win._loading, True
    v = win._vals()
    for key, cb in win.vcombos.items():
        cb.remove_all()
        for i in "012":
            cb.append(i, i18n.tr("v_" + i))
        cb.set_active_id(str(v[key]))
    win._loading = old
