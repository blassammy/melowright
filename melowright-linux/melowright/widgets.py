"""Kayan yazi, kapak resmi ve albumden renk."""
import colorsys
import threading
import urllib.request

import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
gi.require_version("PangoCairo", "1.0")
from gi.repository import Gtk, Gdk, GdkPixbuf, GLib, Pango, PangoCairo

from . import theme
from . import skins
from . import fontweight

FONTS = {"title": "", "artist": ""}  # bos: temanin fontu


def load_fonts():
    t = skins.get_flag("title_font", "") or ""
    a = t if skins.get_flag("same_font", False) else skins.get_flag("artist_font", "") or ""
    FONTS.update(title=t, artist=a, same=bool(skins.get_flag("same_font", False)))


load_fonts()


def font_desc(kind):
    fd = Pango.FontDescription(FONTS.get(kind) or str(theme.current["font"]))
    fd.set_size(int(theme.current[kind + "_size"]) * Pango.SCALE)
    key = "title" if kind == "artist" and FONTS.get("same") else kind
    return fontweight.apply_to(fd, key + "_font")

SPEED = 25.0   # px / saniye
PAUSE = 2.0    # basta ve sonda bekleme (saniye)


class Marquee(Gtk.DrawingArea):
    """Sigmayan yaziyi yavasca kaydirir."""

    def __init__(self, kind, max_chars):
        super().__init__()
        self.kind = kind  # "title" / "artist"
        self.max_chars = max_chars
        self.text = ""
        self.partner = self.owner = None  # tek satir modu
        self._t0 = GLib.get_monotonic_time()
        self.connect("draw", self._draw)
        GLib.timeout_add(40, self._step)

    def set_text(self, text):
        self.text = text or ""
        self._t0 = GLib.get_monotonic_time()
        self.set_tooltip_text(self.text or None)
        self.queue_resize()
        self.queue_draw()
        if self.owner:
            self.owner._t0 = self._t0
            self.owner.refresh()

    def _content(self):
        if not self.partner or not self.partner.text:
            return self._layout(self.text)
        layout = self._layout("")
        layout.set_markup('%s<span foreground="%s" font_desc="%s">  \u2022  %s</span>' % (
            GLib.markup_escape_text(self.text), theme.current["artist_color"],
            GLib.markup_escape_text(font_desc("artist").to_string()),
            GLib.markup_escape_text(self.partner.text)), -1)
        return layout

    def refresh(self):
        self.queue_resize()
        self.queue_draw()

    def _layout(self, text):
        layout = self.create_pango_layout(text)
        layout.set_font_description(font_desc(self.kind))
        layout.set_single_paragraph_mode(True)
        return layout

    def do_get_preferred_width(self):
        full = self._content().get_pixel_size()[0]
        cap = self._layout("x" * self.max_chars).get_pixel_size()[0]
        nat = min(full, cap) + 1
        return min(30, nat), nat

    def do_get_preferred_height(self):
        h = (self._content() if self.text else self._layout("X")).get_pixel_size()[1]
        return h, h

    def _overflow(self):
        return self._content().get_pixel_size()[0] - self.get_allocated_width()

    def _step(self):
        if self.get_mapped() and self._overflow() > 0:
            self.queue_draw()
        return True

    def _draw(self, w, cr):
        layout = self._content()
        over = layout.get_pixel_size()[0] - w.get_allocated_width()
        off = 0.0
        if over > 0:
            move = over / SPEED
            t = ((GLib.get_monotonic_time() - self._t0) / 1e6) % (move + 2 * PAUSE)
            off = min(max(t - PAUSE, 0.0), move) * SPEED
        c = Gdk.RGBA()
        c.parse(str(theme.current[self.kind + "_color"]))
        cr.rectangle(0, 0, w.get_allocated_width(), w.get_allocated_height())
        cr.clip()
        cr.set_source_rgba(c.red, c.green, c.blue, c.alpha)
        cr.move_to(-off, 0)
        PangoCairo.show_layout(cr, layout)
        return False


class Cover(Gtk.DrawingArea):
    """Mini modda gorunen album kapagi."""

    SIZE = 36

    def __init__(self):
        super().__init__()
        self.pix = None
        self.set_size_request(self.SIZE, self.SIZE)
        self.connect("draw", self._draw)

    def set_pixbuf(self, pix):
        self.pix = (pix.scale_simple(self.SIZE * 2, self.SIZE * 2,
                                     GdkPixbuf.InterpType.BILINEAR) if pix else None)
        self.queue_draw()

    def _draw(self, w, cr):
        s, r = float(self.SIZE), 6.0
        cr.translate((w.get_allocated_width() - s) / 2, (w.get_allocated_height() - s) / 2)
        cr.new_sub_path()
        cr.arc(s - r, r, r, -1.5708, 0)
        cr.arc(s - r, s - r, r, 0, 1.5708)
        cr.arc(r, s - r, r, 1.5708, 3.1416)
        cr.arc(r, r, r, 3.1416, 4.7124)
        cr.close_path()
        if self.pix is None:
            cr.set_source_rgba(0.5, 0.5, 0.5, 0.25)
            cr.fill()
            return False
        cr.clip()
        cr.scale(0.5, 0.5)
        Gdk.cairo_set_source_pixbuf(cr, self.pix, 0, 0)
        cr.paint()
        return False


def dominant(pix):
    """Pixbuf'in baskin rengi: (r, g, b) 0-1."""
    small = pix.scale_simple(32, 32, GdkPixbuf.InterpType.BILINEAR)
    data = small.get_pixels()
    n, stride = small.get_n_channels(), small.get_rowstride()
    buckets = {}
    for y in range(32):
        for x in range(32):
            i = y * stride + x * n
            rgb = (data[i] / 255.0, data[i + 1] / 255.0, data[i + 2] / 255.0)
            h, l, s = colorsys.rgb_to_hls(*rgb)
            vivid = s > 0.2 and 0.1 < l < 0.9
            key = (int(h * 12) % 12, int(l * 3)) if vivid else ("grey", int(l * 4))
            b = buckets.setdefault(key, [0.0, 0.0, 0.0, 0.0, 0])
            b[0] += 1.0 + 2.0 * s if vivid else 0.5
            b[1] += rgb[0]
            b[2] += rgb[1]
            b[3] += rgb[2]
            b[4] += 1
    best = max(buckets.values(), key=lambda b: b[0])
    return best[1] / best[4], best[2] / best[4], best[3] / best[4]


def _hex(h, l, s):
    return "#%02x%02x%02x" % tuple(int(round(v * 255)) for v in colorsys.hls_to_rgb(h, l, s))


def palette(rgb):
    """Baskin renkten tema renkleri; yazi her zaman okunur kontrastta."""
    h, l, s = colorsys.rgb_to_hls(*rgb)
    if s < 0.12:
        s = 0.0
    s = min(s, 0.55)
    light = l > 0.68
    if light:
        bg = 0.84
        fg, sub, off, ink = 0.10, 0.26, 0.55, "0, 0, 0"
        liked = "#b3162b"
    else:
        bg = min(max(l, 0.14), 0.24)
        fg, sub, off, ink = 0.95, 0.76, 0.48, "255, 255, 255"
        liked = "#ff5c6c"
    main, soft = _hex(h, fg, s * 0.4), _hex(h, sub, s * 0.5)
    return {
        "bg": _hex(h, bg, s), "border": _hex(h, bg + (-0.16 if light else 0.14), s),
        "title_color": main, "artist_color": soft, "button": main,
        "icon": soft, "icon_active": main, "mode_off": _hex(h, off, s * 0.5),
        "liked": liked, "progress_fill": soft, "knob": main, "row_text": main,
        "hover": "rgba(%s, 0.09)" % ink, "progress_bg": "rgba(%s, 0.16)" % ink,
        "entry_bg": "rgba(%s, 0.1)" % ink,
    }


def _parse(v):
    """'#rrggbb' veya 'rgba(r, g, b, a)' -> (r, g, b, a)."""
    v = str(v).strip()
    if v.startswith("#"):
        return tuple(int(v[i:i + 2], 16) for i in (1, 3, 5)) + (1.0,)
    p = [float(x) for x in v[v.index("(") + 1:v.rindex(")")].split(",")]
    return tuple(p[:3]) + (p[3] if len(p) > 3 else 1.0,)


def mix(a, b, t):
    """a temasindan b paletine t (0-1) oraninda ara renkler."""
    out = {}
    for k, end in b.items():
        x, y = _parse(a.get(k, end)), _parse(end)
        r, g, bl, al = (x[i] + (y[i] - x[i]) * t for i in range(4))
        rgb = (int(round(r)), int(round(g)), int(round(bl)))
        if end.startswith("#"):
            out[k] = "#%02x%02x%02x" % rgb
        else:
            out[k] = "rgba(%d, %d, %d, %.3f)" % (rgb + (al,))
    return out


def fetch(url, done):
    """Kapagi arka planda indirir; done(url, pixbuf_or_None) ana dongude cagrilir."""
    def finish(data):
        pix = None
        if data:
            try:
                loader = GdkPixbuf.PixbufLoader()
                loader.write(data)
                loader.close()
                pix = loader.get_pixbuf()
            except GLib.Error:
                pass
        done(url, pix)
        return False

    def work():
        data = None
        try:
            with urllib.request.urlopen(url, timeout=8) as r:
                data = r.read(4000000)
        except Exception as e:
            print("cover error", e)
        GLib.idle_add(finish, data)
    threading.Thread(target=work, daemon=True).start()
