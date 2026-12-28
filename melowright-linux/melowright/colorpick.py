"""Renk secici: kare alan, ton (ve gerekirse saydamlik) cubugu, hex, ekrandan secme."""
import colorsys

import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
import cairo
from gi.repository import Gtk, Gdk, GLib, GObject
from . import i18n

i18n.STR["tr"]["pick_screen"] = "Ekrandan seç"
i18n.STR["en"]["pick_screen"] = "Pick from screen"
i18n.STR["tr"]["used_colors"] = "Uygulamadaki renkler"
i18n.STR["en"]["used_colors"] = "Used in app"
_css = None
SOURCE = None  # () -> [(kullanildigi yer, Gdk.RGBA)]; ayar penceresi doldurur


def to_css(c):
    """'#rrggbb'; saydamsa 'rgba(r, g, b, a)'."""
    rgb = (round(c.red * 255), round(c.green * 255), round(c.blue * 255))
    if c.alpha >= 0.999:
        return "#%02x%02x%02x" % rgb
    return "rgba(%d, %d, %d, %.2f)" % (rgb + (c.alpha,))


def _style():
    global _css
    if _css is None:
        _css = Gtk.CssProvider()
        _css.load_from_data(b"popover.colorpick { background-color: #1e1e1e; border: 1px solid #555; }")
        Gtk.StyleContext.add_provider_for_screen(
            Gdk.Screen.get_default(), _css, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 5)


def _checker(cr, w, h):
    cr.set_source_rgb(0.55, 0.55, 0.55)
    cr.paint()
    cr.set_source_rgb(0.35, 0.35, 0.35)
    for i in range(int(w // 6) + 1):
        for j in range(int(h // 6) + 1):
            if (i + j) % 2:
                cr.rectangle(i * 6, j * 6, 6, 6)
    cr.fill()


def _ring(cr, x, y):
    for width, grey in ((4, 0), (2, 1)):
        cr.set_source_rgb(grey, grey, grey)
        cr.set_line_width(width)
        cr.arc(x, y, 6, 0, 6.2832)
        cr.stroke()


class ColorButton(Gtk.MenuButton):
    """Gtk.ColorButton yerine gecer: get_rgba, set_rgba, set_use_alpha, color-set."""

    __gsignals__ = {"color-set": (GObject.SignalFlags.RUN_FIRST, None, ())}

    def __init__(self, **kw):
        super().__init__(**kw)
        _style()
        self.h = self.s = self.v = 0.0
        self.a = 1.0
        self.use_alpha = False
        self._src = self._grab = None
        self.swatch = Gtk.DrawingArea()
        self.swatch.set_size_request(30, 20)
        self.swatch.connect("draw", self._draw_swatch)
        self.add(self.swatch)
        self.get_style_context().add_class("color")
        # acilir pencere bastan bagli olmali: yoksa GTK dugmeyi devre disi birakir
        self.pop = Gtk.Popover()
        self.pop.get_style_context().add_class("colorpick")
        self.set_popover(self.pop)
        self._built = False
        self.connect("toggled", self._build)

    # disaridan kullanilan kisim
    def get_rgba(self):
        c = Gdk.RGBA()
        c.red, c.green, c.blue = colorsys.hsv_to_rgb(self.h, self.s, self.v)
        c.alpha = self.a if self.use_alpha else 1.0
        return c

    def set_rgba(self, c):
        if to_css(c) == to_css(self.get_rgba()):
            return  # gri tonlarda ton cubugu sifirlanmasin
        self.h, self.s, self.v = colorsys.rgb_to_hsv(c.red, c.green, c.blue)
        self.a = c.alpha
        self._refresh()

    def set_use_alpha(self, on):
        self.use_alpha = on

    # acilan pencere
    def _build(self, *_):
        if not self.get_active():
            return
        if self._built:
            self._fill_used()
            return
        self._built = True
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10)
        box.set_border_width(12)
        self.sv = self._area(box, 250, 170, self._draw_sv, self._set_sv)
        self.hue = self._area(box, 250, 18, self._draw_hue, self._set_hue)
        self.alpha = None
        if self.use_alpha:
            self.alpha = self._area(box, 250, 18, self._draw_alpha, self._set_alpha)
        row = Gtk.Box(spacing=8)
        self.entry = Gtk.Entry()
        self.entry.set_width_chars(10)
        self.entry.connect("activate", self._typed)
        self.entry.connect("focus-out-event", lambda *_: self._typed(self.entry) and False)
        pick = Gtk.Button(label=i18n.tr("pick_screen"))
        pick.connect("clicked", self._pick_screen)
        row.pack_start(self.entry, True, True, 0)
        row.pack_start(pick, False, False, 0)
        box.pack_start(row, False, False, 0)
        box.pack_start(Gtk.Separator(), False, False, 0)
        box.pack_start(Gtk.Label(label=i18n.tr("used_colors"), xalign=0), False, False, 0)
        self.used = Gtk.Grid(column_spacing=6, row_spacing=6)
        box.pack_start(self.used, False, False, 0)
        self.pop.add(box)
        box.show_all()
        self._fill_used()
        self._refresh()

    def _fill_used(self):
        """Ayni renk tek kare; uzerine gelince kullanildigi yerler yazar."""
        for child in self.used.get_children():
            child.destroy()
        found = {}
        for name, c in (SOURCE() if SOURCE else []):
            if c.alpha < 0.999 and not self.use_alpha:
                continue  # saydam renk burada duz renge donerdi
            found.setdefault(to_css(c), (c, []))[1].append(name)
        for i, (c, names) in enumerate(found.values()):
            area = Gtk.DrawingArea()
            area.set_size_request(22, 22)
            area.add_events(Gdk.EventMask.BUTTON_PRESS_MASK)
            area.set_tooltip_text("\n".join(names))
            area.connect("draw", self._draw_used, c)
            area.connect("button-press-event", self._use, c)
            self.used.attach(area, i % 9, i // 9, 1, 1)
        self.used.show_all()

    def _draw_used(self, w, cr, c):
        width, height = w.get_allocated_width(), w.get_allocated_height()
        if c.alpha < 1:
            _checker(cr, width, height)
        cr.set_source_rgba(c.red, c.green, c.blue, c.alpha)
        cr.rectangle(0, 0, width, height)
        cr.fill()
        cr.set_source_rgb(0.45, 0.45, 0.45)
        cr.set_line_width(1)
        cr.rectangle(0.5, 0.5, width - 1, height - 1)
        cr.stroke()

    def _use(self, _w, _e, c):
        self.h, self.s, self.v = colorsys.rgb_to_hsv(c.red, c.green, c.blue)
        self.a = c.alpha
        self._changed()
        return True

    def _area(self, box, w, h, draw, pick):
        area = Gtk.DrawingArea()
        area.set_size_request(w, h)
        area.add_events(Gdk.EventMask.BUTTON_PRESS_MASK | Gdk.EventMask.BUTTON1_MOTION_MASK)

        def on(widget, e):
            x = min(max(e.x / max(widget.get_allocated_width(), 1), 0), 1)
            y = min(max(e.y / max(widget.get_allocated_height(), 1), 0), 1)
            pick(x, y)
            self._changed()
            return True

        area.connect("draw", draw)
        area.connect("button-press-event", on)
        area.connect("motion-notify-event", on)
        box.pack_start(area, False, False, 0)
        return area

    def _set_sv(self, x, y):
        self.s, self.v = x, 1 - y

    def _set_hue(self, x, _y):
        self.h = min(x, 0.9999)

    def _set_alpha(self, x, _y):
        self.a = x

    def _draw_swatch(self, w, cr):
        width, height = w.get_allocated_width(), w.get_allocated_height()
        c = self.get_rgba()
        if c.alpha < 1:
            _checker(cr, width, height)
        cr.set_source_rgba(c.red, c.green, c.blue, c.alpha)
        cr.rectangle(0, 0, width, height)
        cr.fill()
        cr.set_source_rgb(0.45, 0.45, 0.45)
        cr.set_line_width(1)
        cr.rectangle(0.5, 0.5, width - 1, height - 1)
        cr.stroke()

    def _draw_sv(self, w, cr):
        width, height = w.get_allocated_width(), w.get_allocated_height()
        g = cairo.LinearGradient(0, 0, width, 0)
        g.add_color_stop_rgb(0, 1, 1, 1)
        g.add_color_stop_rgb(1, *colorsys.hsv_to_rgb(self.h, 1, 1))
        cr.set_source(g)
        cr.paint()
        g = cairo.LinearGradient(0, 0, 0, height)
        g.add_color_stop_rgba(0, 0, 0, 0, 0)
        g.add_color_stop_rgba(1, 0, 0, 0, 1)
        cr.set_source(g)
        cr.paint()
        _ring(cr, self.s * width, (1 - self.v) * height)

    def _draw_hue(self, w, cr):
        width, height = w.get_allocated_width(), w.get_allocated_height()
        g = cairo.LinearGradient(0, 0, width, 0)
        for i in range(7):
            g.add_color_stop_rgb(i / 6, *colorsys.hsv_to_rgb(i / 6, 1, 1))
        cr.set_source(g)
        cr.paint()
        _ring(cr, self.h * width, height / 2)

    def _draw_alpha(self, w, cr):
        width, height = w.get_allocated_width(), w.get_allocated_height()
        _checker(cr, width, height)
        rgb = colorsys.hsv_to_rgb(self.h, self.s, self.v)
        g = cairo.LinearGradient(0, 0, width, 0)
        g.add_color_stop_rgba(0, *rgb, 0)
        g.add_color_stop_rgba(1, *rgb, 1)
        cr.set_source(g)
        cr.paint()
        _ring(cr, self.a * width, height / 2)

    def _refresh(self):
        self.swatch.queue_draw()
        if not self._built:
            return
        for area in (self.sv, self.hue, self.alpha):
            if area:
                area.queue_draw()
        c = self.get_rgba()
        c.alpha = 1.0
        self.entry.set_text(to_css(c))

    def _changed(self):
        self._refresh()
        if self._src is None:  # surukluyorken saniyede en fazla ~16 kez uygula
            self._src = GLib.timeout_add(60, self._emit)

    def _emit(self):
        self._src = None
        self.emit("color-set")
        return False

    def _typed(self, entry):
        text = entry.get_text().strip().lstrip("#")
        if len(text) == 3:
            text = "".join(ch * 2 for ch in text)
        try:
            if len(text) != 6:
                raise ValueError
            rgb = [int(text[i:i + 2], 16) / 255 for i in (0, 2, 4)]
        except ValueError:
            self._refresh()
            return False
        c = self.get_rgba()
        c.alpha = 1.0
        if "#" + text.lower() != to_css(c):
            self.h, self.s, self.v = colorsys.rgb_to_hsv(*rgb)
            self._changed()
        return False

    # ekrandan secme (X11): gorunmez bir pencere fareyi tutar
    def _pick_screen(self, *_):
        self.pop.popdown()
        win = self._grab = Gtk.Window(type=Gtk.WindowType.POPUP)
        win.resize(1, 1)
        win.move(-10, -10)
        win.add_events(Gdk.EventMask.BUTTON_PRESS_MASK | Gdk.EventMask.KEY_PRESS_MASK)
        win.connect("button-press-event", self._picked)
        win.connect("key-press-event", lambda _w, e: e.keyval == Gdk.KEY_Escape and self._end_pick())
        win.show()
        GLib.timeout_add(120, self._grab_seat)

    def _grab_seat(self):
        if self._grab is None:
            return False
        display = Gdk.Display.get_default()
        status = display.get_default_seat().grab(
            self._grab.get_window(), Gdk.SeatCapabilities.ALL, False,
            Gdk.Cursor.new_from_name(display, "crosshair"), None, None)
        if status != Gdk.GrabStatus.SUCCESS:
            print("colorpick: grab", status)
            self._end_pick()
        return False

    def _picked(self, _w, e):
        x, y = int(e.x_root), int(e.y_root)
        left = e.button == 1
        self._end_pick()
        if left:
            pix = Gdk.pixbuf_get_from_window(Gdk.get_default_root_window(), x, y, 1, 1)
            if pix:
                data = pix.get_pixels()
                self.h, self.s, self.v = colorsys.rgb_to_hsv(*(data[i] / 255 for i in range(3)))
                self._changed()
        return True

    def _end_pick(self):
        if self._grab is not None:
            Gdk.Display.get_default().get_default_seat().ungrab()
            self._grab.destroy()
            self._grab = None
        return True
