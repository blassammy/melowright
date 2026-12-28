"""Settings window: skin, language, sizes, colors. Live preview; Cancel reverts."""
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk, Gdk, GLib, Pango

from . import skins
from . import theme
from . import widgets
from . import fontweight
from . import colorpick
from . import i18n
from .i18n import tr

SPINS = [("title_size", 6, 24), ("artist_size", 6, 24),
         ("radius", 0, 30), ("progress_h", 1, 12)]
COLORS = ["bg", "border", "title_color", "artist_color", "button", "icon",
          "icon_active", "mode_off", "liked", "progress_fill", "progress_bg", "knob", "row_text"]


# sekme -> (bolum basligi, ayarlar); ekrandaki sira budur
SECTIONS = (
    ("general", ((None, ("language", "width_mode", "anchor", "top_bar", "res_bar", "start_login")),
                 )),
    ("layout", ((None, ("layout_kind", "layout", "row1_align", "row2_align",
                        "oneline", "slim", "btn_gap", "btn_size",
                        "text_h", "text_valign", "ctrl_h", "ctrl_valign", "show_dev")),)),
    ("appearance", (("sec_theme", ("skin", "new_skin")),
                    ("sec_bg", ("opacity_same", "opacity_bar")),
                    ("sec_shape", ("radius",)),
                    ("sec_prog", ("prog_mode", "fill_strength", "progress_h")))),
    ("colors", ()),
    ("lyrics", (("sec_show", ("lyr_show", "lyr_inline", "lyr_lines", "lyr_compact")),
                ("sec_look", ("lyr_theme", "lyr_bg", "opacity_lyrics", "lyr_color")),
                ("sec_window", ("lyr_pos", "top_lyrics", "res_lyrics")),
                ("sec_none", ("lyr_none", "lyr_msg_same", "lyr_msg_color")))),
    ("fonts", (("sec_f_bar", ("same_font", "title_font", "artist_font", "font_reset",
                              "title_size", "artist_size")),
               ("sec_f_lyr", ("lyr_font", "lyr_size", "lyr_msg_font", "lyr_msg_size")),
               ("sec_ui_head", ("ui_head_font", "ui_head_size")),
               ("sec_ui_body", ("ui_body_font", "ui_body_size")),
               ("sec_ui_tab", ("ui_tab_font", "ui_tab_size")),
               ("sec_ui_btn", ("ui_btn_font", "ui_btn_size")))),
    ("interface", (("sec_ui_win", ("ui_win_bg", "ui_win_hover", "ui_win_top", "ui_win_line", "ui_win_accent")),
                   ("sec_ui_colors", ("ui_head_color", "ui_body_color", "ui_tab_color",
                                      "ui_btn_color", "ui_reset")))),
)

i18n.STR["tr"]["new_skin"] = "Yeni tema"
i18n.STR["en"]["new_skin"] = "New skin"


def _hex(rgba):
    return colorpick.to_css(rgba)


class SettingsWindow(Gtk.Window):
    def __init__(self, bar):
        super().__init__()
        self.bar = bar
        self.saved = False
        self._loading = True
        self.orig_lang = i18n.get_lang()
        self.ov = skins.sanitize(skins._read_settings().get("overrides", {}))
        self.set_position(Gtk.WindowPosition.CENTER)
        self.set_keep_above(True)
        self.set_resizable(True)
        self.set_name("melowright-settings")
        # connect_after: acik liste/renk kutusu Esc'i once kendisi alir
        self.connect_after("key-press-event", lambda _w, ev: (
            self.destroy() if ev.keyval == Gdk.KEY_Escape else None) and False)
        self.connect("map", lambda *_: GLib.idle_add(self._lock_width))

        vb = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=12)
        for m in ("start", "end", "top", "bottom"):
            getattr(vb, "set_margin_" + m)(16)
        outer = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        self.add(outer)
        outer.pack_start(vb, True, True, 0)

        book = self.book = Gtk.Notebook()
        vb.pack_start(book, True, True, 0)
        x = Gtk.Button(label="\u2715")
        x.set_relief(Gtk.ReliefStyle.NONE)
        x.connect("clicked", lambda *_: self.destroy())
        x.show()
        book.set_action_widget(x, Gtk.PackType.END)
        self.lbls, self.wid = {}, {}

        def row(_i, key, widget):  # yerlesimi SECTIONS belirler
            self.lbls[key], self.wid[key] = Gtk.Label(xalign=0), widget

        from . import lyrics_tab
        self.lyr = lyrics_tab.LyricsTab(self, row)
        from . import uifont
        self.uif = uifont.Rows(self, row)

        self.skin = Gtk.ComboBoxText()
        for n in skins.list_skins():
            self.skin.append(n, n)
        if not self.skin.set_active_id(skins.get_selected()):
            self.skin.set_active_id("dark")
        self.skin.connect("changed", self._on_skin)
        row(0, "skin", self.skin)

        self.lang = Gtk.ComboBoxText()
        self.lang.append("en", "English")
        self.lang.append("tr", "Türkçe")
        self.lang.set_active_id(i18n.get_lang())
        self.lang.connect("changed", self._on_lang)
        row(1, "language", self.lang)

        self._wm = self.bar._width_mode()
        self.width_mode = Gtk.ComboBoxText()
        row(2, "width_mode", self.width_mode)

        self._an = self.bar._anchor()
        self.anchor = Gtk.ComboBoxText()
        row(3, "anchor", self.anchor)
        from . import barorder
        self._ord = barorder.get()
        self.order = Gtk.ComboBoxText()
        row(-1, "layout", self.order)

        v = self._vals()
        self.spins = {}
        for i, (key, lo, hi) in enumerate(SPINS, start=4):
            sp = Gtk.SpinButton.new_with_range(lo, hi, 1)
            sp.set_value(v[key])
            sp.connect("value-changed", self._on_spin, key)
            self.spins[key] = sp
            row(i, key, sp)

        self.lyr_compact = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        self.lyr_compact.set_active(bool(skins.get_flag("lyr_compact", False)))
        row(8, "lyr_compact", self.lyr_compact)

        self.oneline = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        self.oneline.set_active(bool(skins.get_flag("oneline", False)))
        row(9, "oneline", self.oneline)

        self.fonts = {k: skins.get_flag(k, "") or "" for k in ("title_font", "artist_font")}
        self.same_font = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        self.same_font.set_active(bool(skins.get_flag("same_font", False)))
        self.fbtns = {}
        for k, kind in (("title_font", "title"), ("artist_font", "artist")):
            fb = Gtk.FontButton()
            fb.set_show_size(False)
            fb.set_level(Gtk.FontChooserLevel.FAMILY | Gtk.FontChooserLevel.STYLE)
            self._show_font(fb, self.fonts[k])
            fb.connect("font-set", self._on_font, k)
            self.fbtns[k] = fb
        for key, w in (("same_font", self.same_font),) + tuple(self.fbtns.items()):
            row(0, key, w)
        self.font_reset = self.wid["font_reset"] = Gtk.Button(halign=Gtk.Align.START)
        self.font_reset.connect("clicked", self._reset_fonts)
        self.same_font.connect("notify::active", lambda *_: self._preview_fonts())
        self.fbtns["artist_font"].set_sensitive(not self.same_font.get_active())

        self.slim = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        self.slim.set_active(bool(skins.get_flag("slim", False)))
        row(10, "slim", self.slim)

        gap = Gtk.SpinButton.new_with_range(0, 30, 1)
        gap.set_value(self._vals()["btn_gap"])
        gap.connect("value-changed", self._on_spin, "btn_gap")
        self.spins["btn_gap"] = gap
        row(11, "btn_gap", gap)
        from . import barsize
        barsize.rows(self, row)

        from . import autostart
        asw = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        asw.set_active(autostart.enabled())
        asw.connect("notify::active", lambda w, _p: autostart.set_enabled(w.get_active()))
        row(0, "start_login", asw)

        self.tops = {}
        from . import strut
        for i, key in enumerate(("top_bar", "res_bar", "top_lyrics", "res_lyrics"), start=12):
            sw = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
            sw.set_active(strut.reserve(key) if key.startswith("res_") else strut.on_top(key))
            self.tops[key] = sw
            row(i, key, sw)

        from . import opacity
        same, op_bar, op_lyr = opacity.saved()
        self.op_same = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        self.op_same.set_active(same)
        row(0, "opacity_same", self.op_same)
        self.op_scales = []
        for key, val in (("opacity_bar", op_bar), ("opacity_lyrics", op_lyr)):
            sc = Gtk.Scale.new_with_range(Gtk.Orientation.HORIZONTAL, 0, 100, 1)
            sc.set_digits(0)
            sc.set_value(val)
            sc.set_size_request(200, -1)
            sc.connect("value-changed", self._on_opacity)
            self.op_scales.append(sc)
            row(0, key, sc)
        self.op_same.connect("notify::active", self._on_opacity)

        from . import progfill
        self._pm, strength = progfill.saved()
        self.prog_mode = Gtk.ComboBoxText()
        row(0, "prog_mode", self.prog_mode)
        self.fill_sc = Gtk.Scale.new_with_range(Gtk.Orientation.HORIZONTAL, 5, 100, 1)
        self.fill_sc.set_digits(0)
        self.fill_sc.set_value(strength)
        self.fill_sc.set_size_request(200, -1)
        row(0, "fill_strength", self.fill_sc)
        self.prog_mode.connect("changed", self._on_prog)
        self.fill_sc.connect("value-changed", self._on_prog)

        self.show_dev = Gtk.Switch(halign=Gtk.Align.START, valign=Gtk.Align.CENTER)
        self.show_dev.set_active(bool(skins.get_flag("show_dev", True)))
        row(0, "show_dev", self.show_dev)

        from . import rows
        self.combos = {}
        sides = ("left", "center", "right")
        for i, (key, ids) in enumerate((("layout", ("joined", "rows", "windows")),
                                        ("row1_align", sides),
                                        ("row2_align", sides)), start=14):
            cb = Gtk.ComboBoxText()
            self.combos[key] = (cb, ids, rows.get(key))
            row(i, "layout_kind" if key == "layout" else key, cb)

        cgrid = Gtk.Grid(column_spacing=12, row_spacing=8)
        self.cbtns = {}
        for i, key in enumerate(COLORS):
            r, c = i // 2, (i % 2) * 2
            lb = Gtk.Label(xalign=0)
            self.lbls["c_" + key] = lb
            btn = colorpick.ColorButton(halign=Gtk.Align.START)
            rgba = Gdk.RGBA()
            rgba.parse(v[key])
            btn.set_rgba(rgba)
            btn.set_use_alpha(key == "progress_bg")
            btn.connect("color-set", self._on_color, key)
            self.cbtns[key] = btn
            cgrid.attach(lb, c, r, 1, 1)
            cgrid.attach(btn, c + 1, r, 1, 1)

        sbox = Gtk.Box(spacing=8)
        self.name_entry = Gtk.Entry()
        self.name_entry.set_max_length(40)
        self.name_entry.set_width_chars(14)
        self.saveas_btn = Gtk.Button()
        self.saveas_btn.connect("clicked", self._save_as)
        sbox.pack_start(self.name_entry, True, True, 0)
        sbox.pack_start(self.saveas_btn, False, False, 0)
        sbox.set_halign(Gtk.Align.START)
        row(0, "new_skin", sbox)
        self.status = Gtk.Label(label="", xalign=0)
        self._add_weights()
        colorpick.SOURCE = self._used_colors
        self._build(cgrid)

        btns = Gtk.Box(spacing=8)
        self.cancel_btn = Gtk.Button()
        self.save_btn = Gtk.Button()
        self.cancel_btn.connect("clicked", lambda *_: self.destroy())
        self.save_btn.connect("clicked", self._save)
        self.apply_btn = Gtk.Button()
        self.apply_btn.connect("clicked", self._apply)
        btns.pack_end(self.save_btn, False, False, 0)
        btns.pack_end(self.apply_btn, False, False, 0)
        btns.pack_end(self.cancel_btn, False, False, 0)
        for button in (self.cancel_btn, self.apply_btn, self.save_btn):
            button.get_style_context().add_class("ui-btn")
        for m in ("start", "end", "top", "bottom"):
            getattr(btns, "set_margin_" + m)(12)
        outer.pack_start(btns, False, False, 0)

        self.connect("destroy", self._on_destroy)
        self.combos["layout"][0].connect("changed", self._sync)
        self.prog_mode.connect("changed", self._sync)
        self.slim.connect("notify::active", self._sync)
        self.same_font.connect("notify::active", self._sync)
        self._retr()
        self._sync()
        self._loading = False
        self._base = self._state()
        self._watch()
        self._timer = GLib.timeout_add(200, self._watch)

    def _used_colors(self):
        """Su an kullanilan renkler: (yer adi, renk)."""
        out = [(self.lbls["c_" + k].get_text(), b.get_rgba()) for k, b in self.cbtns.items()]
        lyr = tr("tab_lyrics")
        for k, b in self.lyr.cbtns.items():
            if self.wid["lyr_" + k].get_sensitive():
                out.append(("%s: %s" % (lyr, self.lbls["lyr_" + k].get_text()), b.get_rgba()))
        ui, cfg = tr("tab_interface"), self.uif.cfg
        pairs = [(("win", k), "ui_win_" + k, getattr(self.uif, k))
                 for k in ("bg", "hover", "line", "top", "accent")]
        pairs += [((p, "color"), "ui_%s_color" % p, b) for p, b in self.uif.colors.items()]
        for (part, key), name, b in pairs:
            # secilmemis ust serit ve vurgu rengi sistem temasindan gelir
            if key in ("top", "accent") and not cfg[part][key]:
                continue
            out.append(("%s: %s" % (ui, self.lbls[name].get_text()), b.get_rgba()))
        return out

    def _sync(self, *_):
        """O an etkisi olmayan ayarlari soluk yapar."""
        from . import lyrics_window
        cfg = lyrics_window.get_cfg()
        layout, ids, saved = self.combos["layout"]
        joined = (layout.get_active_id() or saved) == "joined"
        fill = (self.prog_mode.get_active_id() or self._pm) == "fill"
        slim = self.slim.get_active()
        window = not cfg["inline"]  # ayri soz penceresi
        state = {"layout": joined, "row1_align": not joined, "row2_align": not joined,
                 "oneline": not slim, "progress_h": not (fill or slim),
                 "fill_strength": fill,
                 "opacity_lyrics": window and not self.op_same.get_active()}
        for key in ("lyr_theme", "lyr_bg", "lyr_pos", "top_lyrics", "res_lyrics"):
            state[key] = window
        for key in ("lyr_msg_font", "lyr_msg_size", "lyr_msg_color"):
            state[key] = not cfg["msg_same"]
        for key, on in state.items():
            self.wid[key].set_sensitive(on)
            self.lbls[key].set_sensitive(on)
        # devre disi satirin hem etiketi hem degeri soluk
        for key, w in self.wid.items():
            on = w.get_sensitive()
            if type(w) is Gtk.Box and w.get_children():
                on = on and w.get_children()[0].get_sensitive()
            w.set_opacity(1.0 if on else 0.4)
            if key in self.lbls:
                self.lbls[key].set_opacity(1.0 if on else 0.4)

    def _lock_width(self):
        """Genislik sabit; yukseklik ustten/alttan ayarlanabilir."""
        if not self.get_child():  # pencere bu arada kapandi
            return
        w = self.get_child().get_preferred_width()[1]
        g = Gdk.Geometry()
        g.min_width = g.max_width = w
        g.min_height, g.max_height = 300, 10000
        self.set_geometry_hints(None, g, Gdk.WindowHints.MIN_SIZE | Gdk.WindowHints.MAX_SIZE)
        self.resize(w, self.get_size()[1])

    def _vals(self):
        v = dict(theme.DEFAULT)
        v.update(skins.load_skin(self.skin.get_active_id()) or {})
        v.update(self.ov)
        return v

    def _add_weights(self):
        """Her font seciminin yanina kalinlik dugmesi."""
        fontweight.revert()
        self.wbtns = {}
        for key in ("title_font", "artist_font", "lyr_font", "lyr_msg_font",
                    "ui_head_font", "ui_body_font", "ui_tab_font", "ui_btn_font"):
            box = Gtk.Box(spacing=6)
            box.pack_start(self.wid[key], False, False, 0)
            self.wbtns[key] = fontweight.button(key, self._on_weight)
            box.pack_start(self.wbtns[key], False, False, 0)
            self.wid[key] = box
        self.wbtns["artist_font"].set_sensitive(not self.same_font.get_active())

    def _on_weight(self):
        from . import uifont
        uifont.apply(self.uif.cfg)
        self._fonts_changed()
        for w in Gtk.Window.list_toplevels():
            w.queue_draw()
        GLib.idle_add(self._lock_width)

    def _build(self, cgrid):
        self.pages, self.tabs, self.heads, boxes = {}, {}, {}, {}
        display = Gdk.Display.get_default()
        monitor = display.get_primary_monitor() or display.get_monitor(0)
        max_h = max(monitor.get_workarea().height - 260, 240)
        labels = Gtk.SizeGroup(mode=Gtk.SizeGroupMode.HORIZONTAL)  # sutunlar hizali
        for name, sections in SECTIONS:
            page = boxes[name] = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8)
            page.set_border_width(12)
            self.tabs[name] = Gtk.Label()
            scroll = self.pages[name] = Gtk.ScrolledWindow()
            scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.ALWAYS)
            scroll.set_overlay_scrolling(False)  # cubuk yazilarin ustune binmesin
            scroll.set_propagate_natural_height(True)
            scroll.set_propagate_natural_width(True)
            scroll.set_max_content_height(max_h)
            scroll.add(page)
            self.book.append_page(scroll, self.tabs[name])
            for head, keys in sections:
                if head:
                    lb = self.heads[head] = Gtk.Label(xalign=0, margin_top=16)
                    lb.get_style_context().add_class("ui-head")
                    page.pack_start(lb, False, False, 0)
                    page.pack_start(Gtk.Separator(), False, False, 0)
                grid = Gtk.Grid(column_spacing=12, row_spacing=8)
                page.pack_start(grid, False, False, 0)
                for i, key in enumerate(keys):
                    if key in self.lbls:
                        labels.add_widget(self.lbls[key])
                        grid.attach(self.lbls[key], 0, i, 1, 1)
                    grid.attach(self.wid[key], 1, i, 1, 1)
                if head == "sec_theme":
                    page.pack_start(self.status, False, False, 0)
        boxes["colors"].pack_start(cgrid, False, False, 0)

    def _retr(self):
        self.set_title(tr("settings"))
        for k, lb in self.lbls.items():
            lb.set_text(tr(k))
        for name, lb in self.tabs.items():
            lb.set_text(tr("tab_" + name))
        for name, lb in self.heads.items():
            lb.set_text(tr(name))
        self.lyr.retr()
        self.uif.retr()
        for k, b in self.wbtns.items():
            fontweight.label(b, k)
        _prev = self._loading
        self._loading = True
        from . import barsize
        barsize.retr(self)
        _a = self.width_mode.get_active_id() or self._wm
        self.width_mode.remove_all()
        self.width_mode.append("responsive", tr("wm_responsive"))
        self.width_mode.append("fixed", tr("wm_fixed"))
        self.width_mode.set_active_id(_a)
        _s = self.anchor.get_active_id() or self._an
        self.anchor.remove_all()
        self.anchor.append("left", tr("anchor_left"))
        self.anchor.append("center", tr("anchor_center"))
        self.anchor.append("right", tr("anchor_right"))
        self.anchor.set_active_id(_s)
        _o = self.order.get_active_id() or self._ord
        self.order.remove_all()
        for p in ("tlc", "tcl", "ltc", "lct", "ctl", "clt"):
            self.order.append(p, "  ·  ".join(tr("g_" + k) for k in p))
        self.order.set_active_id(_o)
        _m = self.prog_mode.get_active_id() or self._pm
        self.prog_mode.remove_all()
        self.prog_mode.append("fill", tr("pm_fill"))
        self.prog_mode.append("line", tr("pm_line"))
        self.prog_mode.set_active_id(_m)
        for cb, ids, saved in self.combos.values():
            cur = cb.get_active_id() or saved
            cb.remove_all()
            for v in ids:
                cb.append(v, tr("o_" + v))
            cb.set_active_id(cur)
        self._loading = _prev
        self.name_entry.set_placeholder_text(tr("skin_name"))
        self.saveas_btn.set_label(tr("save_as"))
        self.save_btn.set_label(tr("save"))
        self.cancel_btn.set_label(tr("cancel"))
        self.apply_btn.set_label(tr("apply"))
        self.font_reset.set_label(tr("font_reset"))
        self.status.set_text("")

    def _show_font(self, fb, value):
        d = Pango.FontDescription(value or str(theme.current["font"]))
        d.set_size(10 * Pango.SCALE)
        fb.set_font(d.to_string())

    def _on_font(self, fb, key):
        d = Pango.FontDescription(fb.get_font())
        d.unset_fields(Pango.FontMask.SIZE)
        self.fonts[key] = d.to_string()
        self._preview_fonts()

    def _reset_fonts(self, *_):
        for k, fb in self.fbtns.items():
            self.fonts[k] = ""
            self._show_font(fb, "")
            fontweight.values().pop(k, None)
            fontweight.label(self.wbtns[k], k)
        self._preview_fonts()

    def _preview_fonts(self):
        same = self.same_font.get_active()
        self.fbtns["artist_font"].set_sensitive(not same)
        self.wbtns["artist_font"].set_sensitive(not same)
        widgets.FONTS["same"] = same
        t = self.fonts["title_font"]
        widgets.FONTS.update(title=t, artist=t if same else self.fonts["artist_font"])
        self._fonts_changed()

    def _fonts_changed(self):
        self.bar.title.refresh()
        self.bar.artist.refresh()
        self.bar.set_size_request(120, self.bar.bar_h)
        self.bar._refit()

    def _preview(self):
        self.bar.apply_theme(self._vals())

    def _on_skin(self, *_):
        if self._loading:
            return
        from . import barsize
        self.ov = {k: v for k, v in self.ov.items() if k in barsize.KEYS}
        v = self._vals()
        self._loading = True
        for key, sp in self.spins.items():
            sp.set_value(v[key])
        for key, btn in self.cbtns.items():
            rgba = Gdk.RGBA()
            rgba.parse(v[key])
            btn.set_rgba(rgba)
        self._loading = False
        self._preview()

    def _on_spin(self, sp, key):
        if self._loading:
            return
        self.ov[key] = int(sp.get_value())
        self._preview()

    def _on_color(self, btn, key):
        if self._loading:
            return
        self.ov[key] = _hex(btn.get_rgba())
        self._preview()

    def _op_vals(self):
        return (self.op_same.get_active(),) + tuple(int(s.get_value()) for s in self.op_scales)

    def _on_opacity(self, *_):
        from . import opacity
        self._sync()
        opacity.apply(self.bar, self._op_vals())

    def _prog_vals(self):
        return (self.prog_mode.get_active_id() or self._pm, int(self.fill_sc.get_value()))

    def _on_prog(self, *_):
        if self._loading:
            return
        from . import progfill
        progfill.apply(self.bar, self._prog_vals())

    def _on_lang(self, *_):
        if self._loading:
            return
        i18n.set_lang(self.lang.get_active_id())
        self._retr()
        self.bar.retranslate()
        GLib.idle_add(self._lock_width)

    def _apply_wm(self):
        self.uif.save()
        fontweight.save()
        self.bar.set_anchor(self.anchor.get_active_id() or self._an)
        self.bar.set_width_mode(self.width_mode.get_active_id() or self._wm)
        from . import barorder
        barorder.set_order(self.bar, self.order.get_active_id() or self._ord)
        skins.set_flag("lyr_compact", self.lyr_compact.get_active())
        self.bar.cmp_apply()
        for k, v in self.fonts.items():
            skins.set_flag(k, v)
        skins.set_flag("same_font", self.same_font.get_active())
        widgets.load_fonts()
        self._fonts_changed()
        self.bar.set_mode(oneline=self.oneline.get_active(), slim=self.slim.get_active())
        for k, sw in self.tops.items():
            skins.set_flag(k, sw.get_active())
        skins.set_flag("show_dev", self.show_dev.get_active())
        from . import slim
        slim.dev(self.bar)
        self.bar._refit()
        for k, v in zip(("prog_mode", "fill_strength"), self._prog_vals()):
            skins.set_flag(k, v)
        from . import progfill
        progfill.apply(self.bar)
        for k, v in zip(("bgtr_same", "bgtr_bar", "bgtr_lyrics"), self._op_vals()):
            skins.set_flag(k, v)
        from . import opacity
        opacity.apply(self.bar)
        from . import rows
        rows.set_layout(self.bar, **{k: c[0].get_active_id() or c[2]
                                     for k, c in self.combos.items()})
        self.bar.apply_levels()

    def _state(self):
        """Apply ile kaydedilecek her sey."""
        from . import lyrics_window
        cfg = lyrics_window.get_cfg()
        for k in ("x", "y", "w", "h"):  # soz penceresini suruklemek sayilmaz
            cfg.pop(k)
        combos = [self.width_mode, self.anchor, self.order] + [c[0] for c in self.combos.values()]
        switches = [self.lyr_compact, self.oneline, self.slim, self.show_dev, self.same_font,
                    *self.tops.values()]
        return (self.skin.get_active_id(), self._vals(), i18n.get_lang(),
                [c.get_active_id() for c in combos], [w.get_active() for w in switches],
                dict(self.fonts), self._op_vals(), self._prog_vals(), cfg,
                self.lyr._pos_reset and self.lyr.orig["x"] is not None, self.uif.vals(),
                dict(fontweight.values()))

    def _watch(self):
        self.apply_btn.set_sensitive(self._state() != self._base)
        return True

    def _apply(self, *_):
        """Kaydeder, pencere acik kalir; Cancel artik bu hale doner."""
        self._apply_wm()
        skins.set_selected(self.skin.get_active_id())
        skins.set_overrides(self.ov)
        self.orig_lang = i18n.get_lang()
        self.lyr.commit()
        self._base = self._state()
        self._watch()

    def _save(self, *_):
        self._apply()
        self.saved = True
        self.destroy()

    def _save_as(self, *_):
        name = self.name_entry.get_text().strip()
        err = skins.save_user_skin(name, self._vals())
        if err:
            self.status.set_text(tr(err))
            return
        self._apply_wm()
        skins.set_selected(name)
        skins.set_overrides({})
        self.saved = True
        self.destroy()

    def _on_destroy(self, *_):
        if not self.saved:
            fontweight.revert()
            self.lyr.revert()
            from . import uifont
            uifont.apply()
            from . import progfill
            progfill.apply(self.bar)
            from . import opacity
            opacity.apply(self.bar)
            if i18n.get_lang() != self.orig_lang:
                i18n.set_lang(self.orig_lang)
            self.bar.apply_theme(skins.load_selected())
            self.bar.retranslate()
            widgets.load_fonts()
            self._fonts_changed()
        GLib.source_remove(self._timer)
        self.bar.settings_win = None
