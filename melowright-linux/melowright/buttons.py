"""Cairo ile cizilen dugmeler. Sekiller Android'deki Icons.kt ile ayni (24'luk izgara)."""
import math
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk
from . import theme


def _path(cr, *v):
    cr.move_to(v[0], v[1])
    for i in range(2, len(v), 2):
        cr.line_to(v[i], v[i + 1])


def _soft(cr, *v):
    _path(cr, *v)
    cr.close_path()
    cr.fill_preserve()
    cr.stroke()


def _line(cr, *v):
    _path(cr, *v)
    cr.stroke()


def glyph(cr, kind, filled=False):
    if kind == "play":
        _soft(cr, 8, 5.5, 18.5, 12, 8, 18.5)
    elif kind == "pause":
        _soft(cr, 7, 6, 9.5, 6, 9.5, 18, 7, 18)
        _soft(cr, 14.5, 6, 17, 6, 17, 18, 14.5, 18)
    elif kind == "next":
        _soft(cr, 6, 6.5, 14.5, 12, 6, 17.5)
        _line(cr, 18, 6, 18, 18)
    elif kind == "prev":
        _soft(cr, 18, 6.5, 9.5, 12, 18, 17.5)
        _line(cr, 6, 6, 6, 18)
    elif kind == "shuffle":
        cr.move_to(3, 7); cr.line_to(6, 7); cr.curve_to(11, 7, 13, 17, 18, 17); cr.line_to(21, 17)
        cr.move_to(3, 17); cr.line_to(6, 17); cr.curve_to(11, 17, 13, 7, 18, 7); cr.line_to(21, 7)
        cr.stroke()
        _line(cr, 18, 4, 21, 7, 18, 10)
        _line(cr, 18, 14, 21, 17, 18, 20)
    elif kind == "loop":
        cr.move_to(4, 12); cr.line_to(4, 10); cr.arc(7, 10, 3, math.pi, 1.5 * math.pi); cr.line_to(20, 7)
        cr.stroke()
        cr.move_to(20, 12); cr.line_to(20, 14); cr.arc(17, 14, 3, 0, 0.5 * math.pi); cr.line_to(4, 17)
        cr.stroke()
        _line(cr, 17, 4, 20, 7, 17, 10)
        _line(cr, 7, 14, 4, 17, 7, 20)
    elif kind == "heart":
        cr.move_to(12, 20)
        cr.curve_to(5, 15.5, 2.5, 12, 2.5, 8.5)
        cr.curve_to(2.5, 5.5, 4.8, 3.5, 7.3, 3.5)
        cr.curve_to(9.3, 3.5, 11, 4.7, 12, 6.5)
        cr.curve_to(13, 4.7, 14.7, 3.5, 16.7, 3.5)
        cr.curve_to(19.2, 3.5, 21.5, 5.5, 21.5, 8.5)
        cr.curve_to(21.5, 12, 19, 15.5, 12, 20)
        cr.close_path()
        if filled:
            cr.fill()
        else:
            cr.stroke()
    elif kind == "plus":
        _line(cr, 12, 5, 12, 19)
        _line(cr, 5, 12, 19, 12)
    elif kind == "pc":
        _line(cr, 4, 5, 20, 5, 20, 16, 4, 16, 4, 5)
        _line(cr, 8, 20, 16, 20)
        _line(cr, 12, 16, 12, 20)
    elif kind == "phone":
        _line(cr, 7, 3, 17, 3, 17, 21, 7, 21, 7, 3)
        _line(cr, 11, 18, 13, 18)
    elif kind == "ok":
        _line(cr, 5, 12.5, 10, 17.5, 19, 7)
    elif kind == "err":
        _line(cr, 6, 6, 18, 18)
        _line(cr, 18, 6, 6, 18)
    elif kind == "dup":
        _line(cr, 12, 5, 12, 14)
        cr.arc(12, 18.5, 1, 0, 2 * math.pi)
        cr.fill()


def _begin(w, cr, color):
    """24'luk izgarayi alanin ortasina yerlestirir."""
    k = theme.current["btn_size"] / 100.0 * 20 / 24
    cr.translate((w.get_allocated_width() - 24 * k) / 2.0, (w.get_allocated_height() - 24 * k) / 2.0)
    cr.scale(k, k)
    cr.set_line_width(2)
    cr.set_line_cap(1)
    cr.set_line_join(1)
    cr.set_source_rgb(*theme.rgb(color))


class _Button(Gtk.Button):
    def __init__(self, width=18):
        super().__init__()
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.set_can_focus(False)
        self.area = Gtk.DrawingArea()
        self.area.set_size_request(width, 22)
        self.area.connect("draw", self._draw)
        self.add(self.area)


class PlayButton(_Button):
    def __init__(self, kind, tip):
        self.kind = kind
        super().__init__()
        self.set_tooltip_text(tip)

    def set_kind(self, k):
        if k != self.kind:
            self.kind = k
            self.area.queue_draw()

    def _draw(self, w, cr):
        _begin(w, cr, "icon")
        glyph(cr, self.kind)


class ModeButton(_Button):
    def __init__(self, kind):
        self.kind = kind
        self.on = False
        self.mode = "None"
        super().__init__()

    def update(self, on, mode="None"):
        self.on, self.mode = on, mode
        self.area.queue_draw()

    def _draw(self, w, cr):
        _begin(w, cr, "icon_active" if self.on else "mode_off")
        glyph(cr, self.kind)
        if self.kind == "loop" and self.mode == "Track":
            cr.select_font_face("sans", 0, 1)
            cr.set_font_size(8)
            cr.move_to(9.8, 15)
            cr.show_text("1")
        if self.on:
            cr.arc(12, 23, 1.2, 0, 2 * math.pi)
            cr.fill()


class DevButton(_Button):
    def __init__(self):
        self.kind = "pc"
        super().__init__(22)

    def set_kind(self, k):
        if k != self.kind:
            self.kind = k
            self.area.queue_draw()

    def _draw(self, w, cr):
        _begin(w, cr, "icon")
        glyph(cr, "pc" if self.kind == "pc" else "phone")


class IconButton(_Button):
    """Kalp / arti."""

    def __init__(self, kind):
        self.kind = kind
        self.state = None
        super().__init__()

    def set_state(self, st):
        self.state = st
        self.area.queue_draw()

    def _draw(self, w, cr):
        if self.kind == "heart":
            _begin(w, cr, "liked" if self.state else "icon")
            glyph(cr, "heart", bool(self.state))
            return
        st = self.state if self.state in ("ok", "err", "dup") else None
        _begin(w, cr, "icon_active" if st else "icon")
        glyph(cr, st or "plus")
