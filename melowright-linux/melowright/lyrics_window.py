import json
import math
import cairo
import os
import threading
import gi
gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
gi.require_version("Pango", "1.0")
gi.require_version("PangoCairo", "1.0")
from gi.repository import Gtk, Gdk, GLib, Pango, PangoCairo
from . import skins, theme, lyrics
from .i18n import tr
from .common import BAR_HEIGHT
from .paths import CONFIG_DIR
from . import fontweight

DEFAULTS = {"show": True, "inline": False, "lines": 1, "theme": "same", "bg": "", "color": "", "font": "", "size": 14,
            "x": None, "y": None, "w": 0, "h": 0,
            "msg_same": True, "msg_font": "", "msg_size": 14, "msg_color": "",
            "none": "msg"}
EQ = ("\x00eq",)  # metin yerine frekans animasyonu


OFFSET_FILE = os.path.join(CONFIG_DIR, "lyrics_offsets.json")


def _load_offsets():
    try:
        with open(OFFSET_FILE, encoding="utf-8") as f:
            d = json.load(f)
        return d if isinstance(d, dict) else {}
    except (OSError, ValueError):
        return {}


def _save_offset(song, ms):
    d = _load_offsets()
    if ms:
        d[song] = ms
    else:
        d.pop(song, None)
    try:
        with open(OFFSET_FILE, "w", encoding="utf-8") as f:
            json.dump(d, f, ensure_ascii=False)
    except OSError as err:
        print("offset kaydedilemedi:", err)


def get_cfg():
    c = dict(DEFAULTS)
    d = skins.get_flag("lyrics", {})
    if isinstance(d, dict):
        c.update({k: v for k, v in d.items() if k in DEFAULTS})
    return c


def save_cfg(c):
    skins.set_flag("lyrics", c)


def _rgb(v, fallback=(0.1, 0.1, 0.1)):
    v = str(v).strip().lstrip("#")
    try:
        return tuple(int(v[i:i + 2], 16) / 255.0 for i in (0, 2, 4))
    except ValueError:
        return fallback


def _line_rgba(c, i):
    """Secilen yazi rengi; bossa temanin renkleri. Ikinci satir daha soluk."""
    own = get_cfg()["color"]
    if own:
        return _rgb(own) + (1.0 if i == 0 else 0.6,)
    key = "title_color" if i == 0 else "artist_color"
    return _rgb(c.get(key, "#c4c4c4"), (0.7, 0.7, 0.7)) + (1.0,)


def _rnd(i, k):
    return (math.sin(i * 127.1 + k * 311.7) * 43758.5453) % 1.0


def _draw_eq(cr, w, h, t, rgba):
    """Taklit frekans cubuklari (gercek sesi dinlemez); her biri bagimsiz, rastgele."""
    n = max(1, min(22, int((w - 8) // 8)))
    x0 = (w - (n * 8 - 4)) / 2.0
    top = min(h * 0.6, 26)
    cr.set_source_rgba(*rgba)
    for i in range(n):
        p = t * (4 + 3 * _rnd(i, 7)) + 10 * _rnd(i, 3)
        k = int(p)
        f = p - k
        v = 0.15 + 0.85 * (_rnd(i, k) * (1 - f) + _rnd(i, k + 1) * f)
        cr.rectangle(x0 + i * 8, (h + top) / 2.0 - top * v, 4, top * v)
    cr.fill()


def _style(cfg, c, txt, i):
    """(font, boyut, renk). "Soz yok" mesajinin ayri ayari olabilir."""
    font = cfg["font"] or c.get("font", "Manrope")
    size, rgba = int(cfg["size"]), _line_rgba(c, i)
    if not cfg["msg_same"] and txt == (tr("no_lyrics"),):
        font = cfg["msg_font"] or font
        size = int(cfg["msg_size"])
        if cfg["msg_color"]:
            rgba = _rgb(cfg["msg_color"]) + (1.0,)
    return font, size, rgba


def _weighted(fd, cfg, txt):
    msg = not cfg["msg_same"] and txt == (tr("no_lyrics"),)
    return fontweight.apply_to(fd, "lyr_msg_font" if msg else "lyr_font")


class LyricsBar(Gtk.Window):
    def __init__(self, bar):
        super().__init__()
        self.bar = bar
        self.set_decorated(False)
        self.set_skip_taskbar_hint(True)
        self.set_accept_focus(False)
        self.set_focus_on_map(False)
        from . import strut
        strut.set_level(self, strut.on_top("top_lyrics"))
        self.set_skip_pager_hint(True)
        self.stick()
        self.set_app_paintable(True)
        bar._rgba(self)
        self.area = Gtk.DrawingArea()
        self.area.connect("draw", self._draw)
        self.area.connect_after("draw", self._draw_sync)
        self.add(self.area)
        self._drag = None
        self.add_events(Gdk.EventMask.BUTTON_PRESS_MASK | Gdk.EventMask.BUTTON_RELEASE_MASK
                        | Gdk.EventMask.POINTER_MOTION_MASK)
        self.add_events(Gdk.EventMask.ENTER_NOTIFY_MASK | Gdk.EventMask.LEAVE_NOTIFY_MASK)
        self.connect("enter-notify-event", self._hover_on)
        self.connect("leave-notify-event", self._hover_off)
        self._hover = False
        self._offset = 0
        self.connect("button-press-event", self._press)
        self.connect("motion-notify-event", self._motion)
        self.connect("button-release-event", self._release)
        self.cfg = get_cfg()
        self._key = None
        self._lines = None
        self._found = None
        self._txt = ()
        self._geo = None
        self._anim = 0

    def _edges(self, x, y):
        w, h = self.get_size()
        m = 8
        return (x < m, x > w - m, y < m, y > h - m)

    def _hover_on(self, *_):
        self._hover = True
        self.area.queue_draw()
        return False

    def _hover_off(self, _w, e):
        if e.detail != Gdk.NotifyType.INFERIOR:
            self._hover = False
            self.area.queue_draw()
        return False

    def _sync_rects(self):
        """(adim_ms, x, y, w, h); yalniz fare ustundeyken ve soz varken."""
        if not (self._hover and self._lines):
            return []
        a = self.area.get_allocation()
        h = min(a.height - 6, 22)
        x, y = a.width - 106, (a.height - h) / 2.0
        return [(-500, x, y, 24, h), (0, x + 24, y, 52, h), (500, x + 76, y, 24, h)]

    def _sync_hit(self, px, py):
        for step, x, y, w, h in self._sync_rects():
            if x <= px < x + w and y <= py < y + h:
                return step
        return None

    def _shift(self, step):
        ms = self._offset + step if step else 0
        self._offset = max(-30000, min(30000, ms))
        _save_offset("|".join(map(str, self._key)), self._offset)
        self.area.queue_draw()

    def _draw_sync(self, _w, cr):
        rects = self._sync_rects()
        if not rects:
            return False
        c = self._colors()
        x0, y0, h = rects[0][1], rects[0][2], rects[0][4]
        from . import opacity
        cr.save()
        cr.set_operator(cairo.OPERATOR_SOURCE)  # alttaki yaziyi siler, barin zeminiyle ayni
        cr.set_source_rgba(*_rgb(self.cfg["bg"] or c.get("bg", "#161616")), opacity.alpha("lyrics"))
        cr.rectangle(x0 - 6, y0, 106, h)
        cr.fill()
        cr.restore()
        value = ("%+.1fs" % (self._offset / 1000.0)).replace(".", ",")
        for (step, x, y, w, h), text in zip(rects, ("−", value, "+")):
            lay = PangoCairo.create_layout(cr)
            lay.set_font_description(Pango.FontDescription("Sans 10"))
            lay.set_text(text, -1)
            tw, th = lay.get_pixel_size()
            cr.set_source_rgba(*_line_rgba(c, 0))
            cr.move_to(x + (w - tw) / 2.0, y + (h - th) / 2.0)
            PangoCairo.show_layout(cr, lay)
            if step:
                cr.set_line_width(1)
                cr.rectangle(x + 0.5, y + 0.5, w - 1, h - 1)
                cr.stroke()
        return False

    def _press(self, _w, e):
        if e.button == 1:
            step = self._sync_hit(e.x, e.y)
            if step is not None:
                if e.type == Gdk.EventType.BUTTON_PRESS:
                    self._shift(step)
                return True
        if e.button == 3:
            self.bar._popup_menu(e)
            return True
        if e.button != 1:
            return False
        self._drag = (self._edges(e.x, e.y), e.x_root, e.y_root,
                      tuple(self.get_position()), tuple(self.get_size()), None)
        return True

    def _motion(self, _w, e):
        if self._drag and e.state & Gdk.ModifierType.BUTTON1_MASK:
            (le, ri, to, bo), x0, y0, (x, y), (w, h), _ = self._drag
            dx, dy = int(e.x_root - x0), int(e.y_root - y0)
            nx, ny, nw, nh = x, y, w, h
            if not (le or ri or to or bo):
                nx, ny = x + dx, y + dy
            if ri:
                nw = max(w + dx, 120)
            if le:
                nw = max(w - dx, 120)
                nx = x + w - nw
            if bo:
                nh = max(h + dy, 30)
            if to:
                nh = max(h - dy, 30)
                ny = y + h - nh
            self.resize(nw, nh)
            self.move(nx, ny)
            self._drag = self._drag[:5] + ((nx, ny, nw, nh),)
            return True
        le, ri, to, bo = self._edges(e.x, e.y)
        name = ("n" if to else "s" if bo else "") + ("w" if le else "e" if ri else "")
        gw = self.get_window()
        if gw:
            gw.set_cursor(Gdk.Cursor.new_from_name(
                gw.get_display(), "pointer" if self._sync_hit(e.x, e.y) is not None
                else name + "-resize" if name else "grab"))
        return False

    def _release(self, _w, e):
        if not self._drag:
            return False
        geo, self._drag = self._drag[5], None
        if geo:
            self.cfg = get_cfg()
            self.cfg.update(zip(("x", "y", "w", "h"), geo))
            save_cfg(self.cfg)
            self._geo = geo
        return True

    def reset_geometry(self):
        self.cfg = get_cfg()
        self.cfg.update(x=None, y=None, w=0, h=0)
        save_cfg(self.cfg)
        self._geo = None

    def apply(self):
        self.cfg = get_cfg()
        self._txt = ()
        self.area.queue_draw()
        if self.cfg.get("inline"):
            self.hide()
        self.bar.lyr_inline.refresh(True)

    def _colors(self):
        if self.cfg["theme"] == "same":
            c = dict(theme.current)
        else:
            c = dict(theme.DEFAULT)
            c.update(skins.load_skin(self.cfg["theme"]) or {})
            if self.cfg["theme"] == "album":
                c.update(self.bar._album_pal or {})
        return c

    def _draw(self, w, cr):
        a = w.get_allocation()
        W, H = a.width, a.height
        c = self._colors()
        r = float(c.get("radius", 10))
        br, bg_, bb = _rgb(self.cfg["bg"] or c.get("bg", "#161616"))
        cr.new_sub_path()
        cr.arc(W - r, r, r, -1.5708, 0)
        cr.arc(W - r, H - r, r, 0, 1.5708)
        cr.arc(r, H - r, r, 1.5708, 3.1416)
        cr.arc(r, r, r, 3.1416, 4.7124)
        cr.close_path()
        from . import opacity
        al = opacity.alpha("lyrics")
        cr.set_source_rgba(br, bg_, bb, al)
        cr.fill_preserve()
        cr.set_source_rgba(*_rgb(c.get("border", "#3a3d42")), al)
        cr.set_line_width(1)
        cr.stroke()
        font, size, _ = _style(self.cfg, c, self._txt, 0)
        fd = _weighted(Pango.FontDescription("%s %d" % (font, size)), self.cfg, self._txt)
        if self._txt == EQ:
            _draw_eq(cr, W, H, getattr(self.bar, "_eq_t", 0.0), _line_rgba(c, 0))
            return False
        layouts = []
        for i, t in enumerate(self._txt):
            lay = PangoCairo.create_layout(cr)
            lay.set_font_description(fd)
            lay.set_width((W - 24) * Pango.SCALE)
            lay.set_ellipsize(Pango.EllipsizeMode.END)
            lay.set_alignment(Pango.Alignment.CENTER)
            lay.set_text(t, -1)
            layouts.append(lay)
        total = sum(l.get_pixel_size()[1] for l in layouts)
        y = (H - total) / 2.0
        for i, lay in enumerate(layouts):
            cr.set_source_rgba(*_style(self.cfg, c, self._txt, i)[2])
            cr.move_to(12, y)
            PangoCairo.show_layout(cr, lay)
            y += lay.get_pixel_size()[1]
        return False

    def _load(self, key, artist, title, length_ms):
        import time
        lines = None
        for _i in range(4):
            if self._key != key:
                return
            try:
                lines = lyrics.fetch2(artist, title, length_ms)
            except Exception:
                lines = None
            if lines is not None:
                break
            time.sleep(15)

        def done():
            if self._key == key:
                self._lines = lines or None
                if lines is None:
                    self._found = None
                    self.bar.cmp_set_nl(False)
                else:
                    self._found = bool(lines)
                    self.bar.cmp_set_nl(not lines)
            return False
        GLib.idle_add(done)

    def _reposition(self):
        if self._drag:
            return
        c = self.cfg
        if c["x"] is not None:
            geo = (c["x"], c["y"], c["w"], c["h"])
            if geo != self._geo:
                self._geo = geo
                self.resize(c["w"], c["h"])
                self.move(c["x"], c["y"])
            return
        x, y, w = self.bar._geom()
        by = y
        mon = Gdk.Display.get_default().get_monitor_at_point(x + w // 2, y)
        g = mon.get_geometry()
        gap = 8
        lx = x - gap - w
        if lx < g.x:
            lx = x + w + gap
            if lx + w > g.x + g.width:
                # yanlarda yer yok: kontrol barinin ustune (ust kenardaysa altina)
                lx = max(g.x, min(x, g.x + g.width - w))
                by = y - self.bar.bar_h - gap
                if by < g.y:
                    by = y + self.bar.bar_h + gap
        geo = (lx, by, w, self.bar.bar_h)
        if geo != self._geo:
            self._geo = geo
            self.resize(max(w, 50), self.bar.bar_h)
            self.move(lx, by)

    def _anim_tick(self):
        inline = self.bar.lyr_inline
        target, shown = (inline, inline._txt) if self.cfg.get("inline") else (self.area, self._txt)
        if shown != EQ or not target.get_mapped():
            self._anim = 0
            return False
        if getattr(self.bar, "_playing", False):  # duraklatinca cubuklar da durur
            self.bar._eq_t = getattr(self.bar, "_eq_t", 0.0) + 0.07
            target.queue_draw()
        return True

    def update(self, pos_ms, title, artist, length_ms):
        if not self.cfg["show"] or not self.bar.get_visible():
            self.hide()
            self.bar.lyr_inline.set_txt(())
            if not self.cfg["show"]:
                self.bar.cmp_set_nl(True)
            return
        key = (title, artist, length_ms // 1000)
        if key != self._key:
            self._key = key
            self._lines = None
            self._found = None
            self._txt = ()
            self._offset = _load_offsets().get("|".join(map(str, key)), 0)
            threading.Thread(target=self._load, args=(key, artist, title, length_ms), daemon=True).start()
        if self._found is not None:
            self.bar.cmp_set_nl(not self._found)
        if self._lines:
            txt = tuple(lyrics.line_at(self._lines, pos_ms + self._offset, int(self.cfg["lines"])))
            if txt and txt[0] in ("", "♪"):  # giris / ara muzik
                txt = ("",) if self.cfg["none"] == "blank" else EQ
        else:
            # yukleniyorken bos kalir, soz yoksa mesaj yazar; bar kaybolmaz
            txt = ("",)
            if self._found is False:
                txt = {"eq": EQ, "blank": ("",)}.get(self.cfg["none"], (tr("no_lyrics"),))
        if txt == EQ and not self._anim:
            self._anim = GLib.timeout_add(70, self._anim_tick)
        if self.cfg.get("inline"):
            self.hide()
            self.bar.lyr_inline.set_txt(txt)
            return
        if not txt:
            self.hide()
            return
        if txt != self._txt:
            self._txt = txt
            self.area.queue_draw()
        if not self.get_visible():
            self._geo = None
            self._reposition()
            self.show_all()
        else:
            self._reposition()
        from . import strut
        if self.get_window() and not self._drag and strut.on_top("top_lyrics"):
            self.get_window().raise_()  # kontrol barinin altinda kalmasin


class InlineLyrics(Gtk.DrawingArea):
    W = 230

    def __init__(self, bar):
        super().__init__()
        self.bar = bar
        self._txt = ()
        self.set_no_show_all(True)
        self.set_size_request(self.W, -1)
        self.connect("draw", self._draw)
        self.refresh(False)

    def refresh(self, relayout=True):
        self._cfg = c = get_cfg()
        want = bool(c["show"] and c.get("inline") and not getattr(self.bar, "_cmp", False))
        was = self.get_visible()
        sp = self.bar._spacer
        sp.get_parent().set_child_packing(sp, not want, True, 0, Gtk.PackType.START)
        if want:
            self.show()
        else:
            self.hide()
        self.queue_draw()
        if relayout and want != was:
            GLib.idle_add(self.bar._refit)

    def set_txt(self, txt):
        if txt != self._txt:
            self._txt = txt
            self.queue_draw()

    def _draw(self, w, cr):
        a = w.get_allocation()
        c = dict(theme.current)
        cfg = self._cfg
        font, size, _ = _style(cfg, c, self._txt, 0)
        fd = _weighted(Pango.FontDescription("%s %d" % (font, size)), cfg, self._txt)
        if self._txt == EQ:
            _draw_eq(cr, a.width, a.height, getattr(self.bar, "_eq_t", 0.0), _line_rgba(c, 0))
            return False
        lays = []
        for t in self._txt:
            lay = PangoCairo.create_layout(cr)
            lay.set_font_description(fd)
            lay.set_width((a.width - 4) * Pango.SCALE)
            lay.set_ellipsize(Pango.EllipsizeMode.END)
            lay.set_alignment(Pango.Alignment.CENTER)
            lay.set_text(t, -1)
            lays.append(lay)
        total = sum(l.get_pixel_size()[1] for l in lays)
        y = (a.height - total) / 2.0
        for i, lay in enumerate(lays):
            cr.set_source_rgba(*_style(cfg, c, self._txt, i)[2])
            cr.move_to(2, y)
            PangoCairo.show_layout(cr, lay)
            y += lay.get_pixel_size()[1]
        return False
