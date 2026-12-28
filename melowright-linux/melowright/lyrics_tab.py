"""Ayarlar penceresindeki sarki sozu sekmesi."""
from gi.repository import Gtk, Gdk, Pango
from . import skins, lyrics_window, colorpick
from .i18n import tr

KEYS = ("show", "inline", "lines", "theme", "bg", "color", "font", "size",
        "msg_same", "msg_font", "msg_size", "msg_color", "none")


class LyricsTab:
    def __init__(self, win, row):
        self.win, self.bar = win, win.bar
        self.cbtns = {}
        self._pos_reset = False
        c = self.orig = lyrics_window.get_cfg()

        def switch(key):
            w = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
            w.set_active(bool(c[key]))
            w.connect("notify::active", lambda s, _: self._set(key, s.get_active()))
            row(0, "lyr_" + key, w)

        switch("show")
        switch("inline")
        self.lines = Gtk.ComboBoxText()
        row(0, "lyr_lines", self.lines)
        self.theme = Gtk.ComboBoxText()
        row(0, "lyr_theme", self.theme)
        self.resets = []
        for key in ("bg", "color"):
            box = Gtk.Box(spacing=6)
            cb = colorpick.ColorButton()
            self.cbtns[key] = cb
            cb.connect("color-set", self._color, key)
            rs = Gtk.Button()
            rs.connect("clicked", lambda _b, k=key: self._set(k, ""))
            self.resets.append(rs)
            box.pack_start(cb, False, False, 0)
            box.pack_start(rs, False, False, 0)
            row(0, "lyr_" + key, box)
        fb = Gtk.FontButton()
        fb.set_show_size(False)
        if c["font"]:
            fb.set_font(c["font"])
        fb.connect("font-set", lambda w: self._set(
            "font", Pango.FontDescription(w.get_font()).get_family() or ""))
        row(0, "lyr_font", fb)
        sp = Gtk.SpinButton.new_with_range(8, 48, 1)
        sp.set_value(int(c["size"]))
        sp.connect("value-changed", lambda w: self._set("size", int(w.get_value())))
        row(0, "lyr_size", sp)
        self.none = Gtk.ComboBoxText()
        self.none.connect("changed", lambda w: w.get_active_id() and self._set("none", w.get_active_id()))
        row(0, "lyr_none", self.none)
        same = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        same.set_active(bool(c["msg_same"]))
        row(0, "lyr_msg_same", same)
        mf = Gtk.FontButton()
        mf.set_show_size(False)
        if c["msg_font"]:
            mf.set_font(c["msg_font"])
        mf.connect("font-set", lambda w: self._set(
            "msg_font", Pango.FontDescription(w.get_font()).get_family() or ""))
        row(0, "lyr_msg_font", mf)
        ms = Gtk.SpinButton.new_with_range(8, 48, 1)
        ms.set_value(int(c["msg_size"]))
        ms.connect("value-changed", lambda w: self._set("msg_size", int(w.get_value())))
        row(0, "lyr_msg_size", ms)
        mbox = Gtk.Box(spacing=6)
        mc = colorpick.ColorButton()
        self.cbtns["msg_color"] = mc
        mc.connect("color-set", self._color, "msg_color")
        mr = Gtk.Button()
        mr.connect("clicked", lambda _b: self._set("msg_color", ""))
        self.resets.append(mr)
        mbox.pack_start(mc, False, False, 0)
        mbox.pack_start(mr, False, False, 0)
        row(0, "lyr_msg_color", mbox)

        def on_same(s, _):
            for w in (mf, ms, mbox):
                w.set_sensitive(not s.get_active())
            self._set("msg_same", s.get_active())

        same.connect("notify::active", on_same)
        for w in (mf, ms, mbox):
            w.set_sensitive(not c["msg_same"])
        pos = Gtk.Button()
        pos.connect("clicked", self._reset_pos)
        self.resets.append(pos)
        row(0, "lyr_pos", pos)
        self.lines.connect("changed", lambda w: w.get_active_id() and self._set("lines", int(w.get_active_id())))
        self.theme.connect("changed", lambda w: w.get_active_id() and self._set("theme", w.get_active_id()))

    def retr(self):
        c = lyrics_window.get_cfg()
        for cb, items, cur in (
                (self.none, [(k, tr("none_" + k)) for k in ("msg", "eq", "blank")], c["none"]),
                (self.lines, [("1", tr("line1")), ("2", tr("line2"))], str(c["lines"])),
                (self.theme, [("same", tr("same_bar"))] + [(n, n) for n in skins.list_skins()], c["theme"])):
            cb.remove_all()
            for i, text in items:
                cb.append(i, text)
            if not cb.set_active_id(cur):
                cb.set_active(0)
        for b in self.resets:
            b.set_label(tr("reset"))
        self._show_colors()

    def _set(self, key, value):
        c = lyrics_window.get_cfg()
        if c[key] == value:
            return
        c[key] = value
        if key == "theme":  # yeni temanin renkleri gorunsun
            c["bg"] = c["color"] = ""
        lyrics_window.save_cfg(c)
        self.bar._lyr().apply()
        self._show_colors()
        self.win._sync()

    def _show_colors(self):
        """Kutular gercekte kullanilan rengi gosterir."""
        cfg, th = lyrics_window.get_cfg(), self.bar._lyr()._colors()
        text = cfg["color"] or th.get("title_color", "#c4c4c4")
        eff = {"bg": cfg["bg"] or th.get("bg", "#161616"), "color": text,
               "msg_color": cfg["msg_color"] or text}
        for key, btn in self.cbtns.items():
            rgba = Gdk.RGBA()
            if rgba.parse(eff[key]):
                btn.set_rgba(rgba)

    def _reset_pos(self, *_):
        self._pos_reset = True
        self.bar._lyr().reset_geometry()

    def _color(self, w, key):
        c = w.get_rgba()
        self._set(key, "#%02x%02x%02x" % (round(c.red * 255), round(c.green * 255), round(c.blue * 255)))

    def commit(self):
        self.orig = lyrics_window.get_cfg()
        self._pos_reset = False

    def revert(self):
        for k in KEYS:
            self._set(k, self.orig[k])
        if self._pos_reset:
            c = lyrics_window.get_cfg()
            c.update({k: self.orig[k] for k in ("x", "y", "w", "h")})
            lyrics_window.save_cfg(c)
            ly = self.bar._lyr()
            ly.cfg, ly._geo = c, None
