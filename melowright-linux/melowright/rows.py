"""Duzen: bitisik, iki satir veya ayri pencereler."""
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk, Gdk, GLib
from . import skins

ALIGN = {"left": Gtk.Align.START, "center": Gtk.Align.CENTER, "right": Gtk.Align.END}
DEFAULTS = {"layout": "joined", "row1_align": "center", "row2_align": "center"}
SNAP = 30  # px: bu kadar yaklasan pencereler yapisir
CONTROLS = ("heart_btn", "shuffle_btn", "prev_btn", "play_btn", "next_btn", "loop_btn",
            "plus_btn", "vol", "_vol_btn")


def _group_title(bar, on, align):
    """Iki satirli duzende sarki adi satirda tek basina; ortada ise bara gore ortalanir."""
    box, grp = bar._box, getattr(bar, "_grp", None)
    center = align == Gtk.Align.CENTER
    if grp is not None and (not on or (box.get_center_widget() is grp) != center):
        text = bar.title.get_parent()
        grp.remove(text)
        grp.destroy()
        box.pack_start(text, False, False, 0)
        grp = bar._grp = None
    if on and grp is None:
        text = bar.title.get_parent()
        pos = box.get_children().index(text)
        box.remove(text)
        grp = bar._grp = Gtk.Box()
        grp.pack_start(text, False, False, 0)
        grp.show()
        if center:
            box.set_center_widget(grp)
        else:
            box.pack_start(grp, True, True, 0)
            box.reorder_child(grp, pos)
    if grp is not None:
        grp.set_halign(align)


def get(key):
    return skins.get_flag(key, DEFAULTS[key])


def active(bar):
    return get("layout") == "rows" and not getattr(bar, "_mini", False)


def split(bar):
    return get("layout") in ("rows", "windows") and not getattr(bar, "_mini", False)


class CtrlWindow(Gtk.Window):
    """Dugmelerin ayri, suruklenebilir penceresi."""

    def __init__(self, bar):
        super().__init__()
        self.bar = bar
        self._drag = None
        self.set_decorated(False)
        self.set_skip_taskbar_hint(True)
        self.set_skip_pager_hint(True)
        self.set_accept_focus(False)
        self.set_focus_on_map(False)
        self.set_resizable(False)
        self.stick()
        bar._rgba(self)
        self.get_style_context().add_class("mainbar")
        self.body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        self.body.get_style_context().add_class("barbody")
        self.add(self.body)
        from . import strut
        strut.set_level(self, strut.on_top("top_bar"))
        self.add_events(Gdk.EventMask.BUTTON_PRESS_MASK | Gdk.EventMask.BUTTON_RELEASE_MASK
                        | Gdk.EventMask.POINTER_MOTION_MASK)
        self.connect("button-press-event", self._press)
        self.connect("motion-notify-event", self._motion)
        self.connect("button-release-event", self._release)
        self.connect("delete-event", lambda *_: True)
        bar.connect("show", lambda *_: GLib.timeout_add(250, self.sync))
        bar.connect("hide", lambda *_: self.hide())
        bar.connect("configure-event", lambda *_: GLib.idle_add(self.follow) and False)
        bar.connect("window-state-event", lambda *_: GLib.idle_add(self.sync) and False)

    def docked(self):
        side = skins.get_flag("ctrl_dock")
        return side if side in ("above", "below") and self.get_visible() else None

    def _seam(self, side):
        """Yapisik kenarda koseleri duzlestirir."""
        for win, edge in ((self.bar, {"below": "bottom", "above": "top"}.get(side)),
                          (self, {"below": "top", "above": "bottom"}.get(side))):
            ctx = win.get_style_context()
            for name in ("top", "bottom"):
                (ctx.add_class if name == edge else ctx.remove_class)("join-" + name)

    def follow(self):
        side = self.docked()
        self._seam(side)
        if side and not self._drag:
            x, y, w = self.bar._geom()
            self.set_size_request(w, -1)
            h = self.get_preferred_height()[0]
            y = y + self.bar.bar_h if side == "below" else y - h
            self.resize(w, h)
            if tuple(self.get_position()) != (x, y):
                self.move(x, y)
        return False

    def snap(self):
        """Iki pencere yeterince yakinsa iki satir olarak yapistirir."""
        if not self.get_visible():
            return
        bar = self.bar
        x, y, w = bar._geom()
        h = bar.bar_h
        cx, cy = self.get_position()
        cw, ch = self.get_size()
        side = None
        if cx < x + w and x < cx + cw and max(cy - y - h, y - cy - ch) <= SNAP:
            side = "below" if cy + ch / 2 >= y + h / 2 else "above"
        skins.set_flag("ctrl_dock", side)
        if side:
            g = Gdk.Display.get_default().get_monitor_at_point(x + w // 2, y).get_geometry()
            ny = min(y, g.y + g.height - h - ch) if side == "below" else max(y, g.y + ch)
            if ny != y:
                bar.saved_pos, bar.saved_right = (x, ny), x + w
                bar._write_config()
        else:
            self._seam(None)
            self.set_size_request(-1, -1)
            self.resize(1, 1)
            skins.set_flag("ctrl_pos", [cx, cy])
        bar._refit()
        GLib.timeout_add(80, self.follow)

    def sync(self):
        bar = self.bar
        gw = bar.get_window()
        iconic = bool(gw and gw.get_state() & Gdk.WindowState.ICONIFIED)
        if get("layout") != "windows" or not split(bar) or not bar.get_visible() or iconic:
            self.hide()
            self._seam(None)
            return False
        ctx = self.get_style_context()
        (ctx.add_class if bar._slim() else ctx.remove_class)("slim")
        self.body.show()
        bar._row2.show_all()
        if not self.get_visible():
            self._place()
            self.show()
            GLib.idle_add(bar._refit)
        GLib.timeout_add(80, self.follow)
        return False

    def _place(self):
        size = self.get_preferred_size()[1]
        x, y, _w = self.bar._geom()
        pos = skins.get_flag("ctrl_pos")
        if pos:
            x, y = pos
        else:
            y = y - size.height - 8 if y - size.height - 8 >= 0 else y + self.bar.bar_h + 8
        g = Gdk.Display.get_default().get_monitor_at_point(x, y).get_geometry()
        x = max(g.x, min(x, g.x + g.width - size.width))
        y = max(g.y, min(y, g.y + g.height - size.height))
        self.move(x, y)

    def _press(self, _w, e):
        if e.button == 3:
            self.bar._popup_menu(e)
            return True
        if e.button == 1:
            self._drag = (e.x_root, e.y_root) + tuple(self.get_position())
        return True

    def _motion(self, _w, e):
        if self._drag and e.state & Gdk.ModifierType.BUTTON1_MASK:
            x0, y0, x, y = self._drag
            self.move(int(x + e.x_root - x0), int(y + e.y_root - y0))
        return False

    def _release(self, *_):
        if self._drag:
            start, self._drag = self._drag[2:], None
            if tuple(self.get_position()) != start:
                self.snap()
        return False


def apply(bar):
    """Dugmeleri secili duzene gore satirlara veya pencerelere dagitir."""
    row2 = getattr(bar, "_row2", None)
    on = split(bar)
    if not on and row2 is None:
        return
    box = bar._box
    _group_title(bar, on, ALIGN.get(get("row1_align"), Gtk.Align.START))
    if row2 is None:
        row2 = bar._row2 = Gtk.Box(spacing=4)
        row2.set_margin_start(16)
        row2.set_margin_end(16)
        bar._body.pack_start(row2, False, False, 0)
    src, dst = (box, row2) if on else (row2, box)
    for name in CONTROLS:
        w = getattr(bar, name, None)
        if w is not None and w.get_parent() is src:
            src.remove(w)
            dst.pack_start(w, False, False, 6 if name == "vol" else 0)
    separate = on and get("layout") == "windows"
    ctrl = getattr(bar, "_ctrl", None)
    if separate and ctrl is None:
        ctrl = bar._ctrl = CtrlWindow(bar)
    target = ctrl.body if separate else bar._body
    if row2.get_parent() is not target:
        row2.get_parent().remove(row2)
        target.pack_start(row2, False, False, 0)
    text = bar.title.get_parent()
    align = ALIGN.get(get("row1_align"), Gtk.Align.START) if on else Gtk.Align.FILL
    for w in (text, bar.title, bar.artist):
        w.set_halign(align)
    bar._spacer.set_no_show_all(on or bar._mini)
    bar._spacer.set_visible(not (on or bar._mini))
    row2.set_no_show_all(not on)
    row2.set_visible(on)
    if on:
        slim = bar._slim()
        row2.set_halign(ALIGN.get(get("row2_align"), Gtk.Align.CENTER))
        row2.set_margin_top((4 if slim else 10) if separate else 0)
        row2.set_margin_bottom((4 if slim else 10) if separate else (4 if slim else 12))
        if not separate:
            box.set_margin_bottom(0)
        bar.progress.set_margin_start(10 if slim else 46)
        bar.progress.set_margin_end(10 if slim else 46)
        bar.time_cur.set_margin_start(14)
        bar.time_len.set_margin_end(14)
    else:
        from . import barorder
        barorder.apply(bar, box)
        bar._queue_align()
    bar._apply_gap()
    if ctrl:
        ctrl.sync()


def set_layout(bar, **flags):
    if all(v == get(k) for k, v in flags.items()):
        return
    x, y, w = bar._geom()
    old = bar.bar_h
    for k, v in flags.items():
        skins.set_flag(k, v)
    bar._apply_oneline()
    mon = Gdk.Display.get_default().get_monitor_at_point(x + w // 2, y).get_geometry()
    if y + old // 2 > mon.y + mon.height // 2:
        y += old - bar.bar_h  # alttaysa alt kenar yerinde kalsin
    bar.saved_pos = (x, y)
    bar.saved_right = x + w
    bar._write_config()
    GLib.idle_add(bar._refit)
