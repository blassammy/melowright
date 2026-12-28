"""Cairo ile cizilen dugmeler."""
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk
from . import theme


class ModeButton(Gtk.Button):
    """Ince cizgili shuffle / dongu ikonu (Cairo)."""

    def __init__(self, kind):
        super().__init__()
        self.kind = kind
        self.on = False
        self.mode = "None"
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.set_can_focus(False)
        self.area = Gtk.DrawingArea()
        self.area.set_size_request(18, 22)
        self.area.connect("draw", self._draw)
        self.add(self.area)

    def update(self, on, mode="None"):
        self.on, self.mode = on, mode
        self.area.queue_draw()

    def _draw(self, w, cr):
        col = theme.rgb("icon_active" if self.on else "mode_off")
        cr.set_source_rgb(*col)
        cr.set_line_width(1.3)
        cr.set_line_cap(1)
        cr.set_line_join(1)
        aw, ah = w.get_allocated_width(), w.get_allocated_height()
        k = theme.current["btn_size"] / 100.0
        cr.translate((aw - 18 * k) / 2.0, (ah - 18 * k) / 2.0)
        cr.scale(k, k)
        if self.kind == "shuffle":
            cr.move_to(2, 5); cr.curve_to(8, 5, 8, 13, 14, 13); cr.stroke()
            cr.move_to(2, 13); cr.curve_to(8, 13, 8, 5, 14, 5); cr.stroke()
            cr.move_to(12, 2.8); cr.line_to(14.8, 5); cr.line_to(12, 7.2); cr.stroke()
            cr.move_to(12, 10.8); cr.line_to(14.8, 13); cr.line_to(12, 15.2); cr.stroke()
        else:
            cr.move_to(2.5, 8.5); cr.line_to(2.5, 7.5)
            cr.curve_to(2.5, 5.5, 3.5, 4.5, 5.5, 4.5)
            cr.line_to(14, 4.5); cr.stroke()
            cr.move_to(12, 2.5); cr.line_to(14.2, 4.5); cr.line_to(12, 6.5); cr.stroke()
            cr.move_to(15.5, 9.5); cr.line_to(15.5, 10.5)
            cr.curve_to(15.5, 12.5, 14.5, 13.5, 12.5, 13.5)
            cr.line_to(4, 13.5); cr.stroke()
            cr.move_to(6, 11.5); cr.line_to(3.8, 13.5); cr.line_to(6, 15.5); cr.stroke()
            if self.mode == "Track":
                cr.select_font_face("sans", 0, 1)
                cr.set_font_size(7)
                cr.move_to(7.2, 11)
                cr.show_text("1")
        if self.on:
            cr.arc(9, 18.3, 0.9, 0, 6.2832)
            cr.fill()


class DevButton(Gtk.Button):
    def __init__(self):
        super().__init__()
        self.kind = "pc"
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.set_can_focus(False)
        self.area = Gtk.DrawingArea()
        self.area.set_size_request(22, 22)
        self.area.connect("draw", self._draw)
        self.add(self.area)

    def set_kind(self, k):
        if k != self.kind:
            self.kind = k
            self.area.queue_draw()

    def _draw(self, w, cr):
        aw, ah = w.get_allocated_width(), w.get_allocated_height()
        k = theme.current["btn_size"] / 100.0
        cr.translate((aw - 18 * k) / 2.0, (ah - 18 * k) / 2.0)
        cr.scale(k, k)
        cr.set_line_width(1.4)
        cr.set_line_cap(1)
        cr.set_line_join(1)
        cr.set_source_rgb(*theme.rgb("icon"))
        if self.kind == "pc":
            cr.rectangle(2, 3, 14, 9); cr.stroke()
            cr.move_to(9, 12); cr.line_to(9, 15); cr.stroke()
            cr.move_to(5.5, 15.5); cr.line_to(12.5, 15.5); cr.stroke()
        else:
            cr.rectangle(5, 1.5, 8, 15); cr.stroke()
            cr.move_to(8, 13.8); cr.line_to(10, 13.8); cr.stroke()


class IconButton(Gtk.Button):
    """Cairo ile cizilen kalp / arti ikonu."""

    def __init__(self, kind):
        super().__init__()
        self.kind = kind
        self.state = None
        self.set_relief(Gtk.ReliefStyle.NONE)
        self.set_can_focus(False)
        self.area = Gtk.DrawingArea()
        self.area.set_size_request(18, 22)
        self.area.connect("draw", self._draw)
        self.add(self.area)

    def set_state(self, st):
        self.state = st
        self.area.queue_draw()

    def _draw(self, w, cr):
        aw, ah = w.get_allocated_width(), w.get_allocated_height()
        k = theme.current["btn_size"] / 100.0
        cr.translate((aw - 18 * k) / 2.0, (ah - 18 * k) / 2.0)
        cr.scale(k, k)
        cr.set_line_width(1.4)
        cr.set_line_cap(1)
        cr.set_line_join(1)
        if self.kind == "heart":
            cr.move_to(9, 15.6)
            cr.curve_to(3, 11.4, 1.2, 8.6, 1.2, 6.2)
            cr.curve_to(1.2, 3.9, 2.9, 2.4, 4.9, 2.4)
            cr.curve_to(6.7, 2.4, 8.2, 3.4, 9, 4.9)
            cr.curve_to(9.8, 3.4, 11.3, 2.4, 13.1, 2.4)
            cr.curve_to(15.1, 2.4, 16.8, 3.9, 16.8, 6.2)
            cr.curve_to(16.8, 8.6, 15, 11.4, 9, 15.6)
            cr.close_path()
            if self.state:
                cr.set_source_rgb(*theme.rgb("liked"))
                cr.fill()
            else:
                cr.set_source_rgb(*theme.rgb("icon"))
                cr.stroke()
            return
        cr.set_source_rgb(*theme.rgb("icon"))
        st = self.state
        if st == "ok":
            cr.set_source_rgb(*theme.rgb("icon_active"))
            cr.move_to(3.5, 9.5); cr.line_to(7.5, 13.5); cr.line_to(14.5, 4.5); cr.stroke()
        elif st == "err":
            cr.set_source_rgb(*theme.rgb("icon_active"))
            cr.move_to(4, 4); cr.line_to(14, 14); cr.stroke()
            cr.move_to(14, 4); cr.line_to(4, 14); cr.stroke()
        elif st == "dup":
            cr.set_source_rgb(*theme.rgb("icon_active"))
            cr.move_to(9, 3); cr.line_to(9, 10.5); cr.stroke()
            cr.arc(9, 14, 0.9, 0, 6.2832); cr.fill()
        else:
            cr.move_to(3.5, 9); cr.line_to(14.5, 9); cr.stroke()
            cr.move_to(9, 3.5); cr.line_to(9, 14.5); cr.stroke()
