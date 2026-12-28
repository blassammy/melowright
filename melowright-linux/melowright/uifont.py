"""Ayarlar penceresinin baslik ve govde yazisi: font, boyut, renk."""
import os
import shutil
import subprocess
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
gi.require_version("PangoCairo", "1.0")
from gi.repository import Gtk, Gdk, GLib, Pango, PangoCairo
from . import skins
from . import theme
from . import fontweight
from . import colorpick
from .i18n import tr

DOCS = os.path.expanduser("~/Documents")
APP_DIR = os.path.expanduser("~/.local/share/fonts/melowright")
SKIP = {"node_modules", "venv", "build", "dist"}
PARTS = ("head", "body", "tab", "btn")
DEFAULTS = {"head": {"family": "Gambetta", "size": 16, "color": ""},
            "body": {"family": "Gambetta", "size": 11, "color": ""},
            "tab": {"family": "Gambetta", "size": 11, "color": ""},
            "btn": {"family": "Gambetta", "size": 11, "color": ""}}
_css = None


def sync():
    """Documents altindaki fontlari uygulama font klasorune kopyalar."""
    new = False
    try:
        os.makedirs(APP_DIR, exist_ok=True)
        for root, dirs, files in os.walk(DOCS):
            dirs[:] = [x for x in dirs if x not in SKIP and not x.startswith(".")]
            for f in files:
                dst = os.path.join(APP_DIR, f)
                if f.lower().endswith((".ttf", ".otf")) and not os.path.exists(dst):
                    shutil.copy(os.path.join(root, f), dst)
                    new = True
        if new:
            subprocess.run(["fc-cache", "-f", APP_DIR], check=False)
    except OSError as e:
        print("fonts:", e)


def families():
    """(uygulama fontlari, sistem fontlari)"""
    try:
        out = subprocess.run(["fc-scan", "--format", "%{family[0]}\n", APP_DIR],
                             capture_output=True, text=True).stdout
    except OSError:
        out = ""
    app = set(filter(None, out.splitlines()))
    every = {f.get_name() for f in PangoCairo.FontMap.get_default().list_families()}
    return sorted(app, key=str.lower), sorted(every - app, key=str.lower)


def saved():
    v = skins.get_flag("ui_font", {})
    v = v if isinstance(v, dict) else {}
    out = {p: dict(DEFAULTS[p], **v.get(p, {})) for p in PARTS}
    out["win"] = dict({"bg": "", "hover": "", "line": "", "top": "", "accent": ""}, **v.get("win", {}))
    return out


def apply(cfg=None):
    global _css
    cfg = cfg or saved()
    if _css is None:
        _css = Gtk.CssProvider()
        Gtk.StyleContext.add_provider_for_screen(
            Gdk.Screen.get_default(), _css, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 4)
    w, out = "#melowright-settings", []
    # ayarlar penceresi bar temasindan bagimsiz: renkler varsayilan temadan
    d = theme.DEFAULT
    bg = cfg["win"]["bg"] or d["bg"]
    for sel, rule in (
            ("{w}", "background-color: %s; border-color: %s;" % (bg, d["border"])),
            ("{w} notebook, {w} notebook header, {w} notebook stack",
             "background-color: %s; border-color: %s;" % (bg, d["border"])),
            ("{w}, {w} *", "color: %s;" % d["row_text"]),
            ("{w} entry, {w} spinbutton",
             "background: %s; caret-color: %s;" % (d["entry_bg"], d["row_text"])),
            ("{w} button:hover, {w} notebook tab:hover, {w} treeview.view:hover",
             "background-image: none; background-color: %s;" % (cfg["win"]["hover"] or d["hover"])),
            ("{w} notebook tab:checked", "box-shadow: inset 0 -2px %s;" % (cfg["win"]["line"] or d["icon_active"])),
            ("{w} scale trough", "background-color: %s;" % d["progress_bg"]),
            ("{w} scale highlight", "background-color: %s;" % d["progress_fill"]),
            ("{w} scale slider", "background: %s;" % d["knob"])):
        out.append("%s { %s }" % (sel.format(w=w), rule))
    ac = cfg["win"]["accent"]
    if ac:  # anahtar, kaydirici ve odak rengi
        def rule(sels, body):
            out.append("%s { %s }" % (", ".join("%s %s" % (w, x) for x in sels), body))
        rule(("switch:checked",), "background-image: none; background-color: alpha(%s, 0.35); "
             "border-color: %s;" % (ac, ac))
        rule(("switch:checked slider", "switch slider:checked", "switch slider:hover",
              "switch:focus slider", "scale slider:hover", "scale slider:active",
              "scale slider:focus", "entry:focus", "spinbutton:focus"), "border-color: %s;" % ac)
        rule(("scale highlight",), "background-image: none; background-color: %s; "
             "border-color: %s;" % (ac, ac))
    top = cfg["win"]["top"]
    if top:  # sistem temasinin secili sekme ust seridi
        out.append("%s notebook tab:checked { border-image: none; background-image: none; "
                   "border-top-color: %s; box-shadow: inset 0 2px %s, inset 0 -2px %s; }"
                   % (w, top, top, cfg["win"]["line"] or d["icon_active"]))
    for part, sel in (("body", "%s, %s *" % (w, w)), ("head", w + " label.ui-head"),
                      ("tab", w + " notebook tab label"), ("btn", w + " button.ui-btn label")):
        c = cfg[part]
        family = str(c["family"]).replace('"', "").replace("\\", "")
        out.append('%s { font-family: "%s"; font-size: %dpt; }' % (sel, family, int(c["size"])))
        if c["color"]:
            if part == "body":
                sel = "%s label, %s entry, %s spinbutton" % (w, w, w)
            out.append("%s { color: %s; }" % (sel, c["color"]))
    out.append(w + " label.ui-head, " + w + " notebook tab label { font-weight: 500; }")
    for part, sel in (("body", "%s, %s *" % (w, w)), ("head", w + " label.ui-head"),
                      ("tab", w + " notebook tab label"), ("btn", w + " button.ui-btn label")):
        weight = fontweight.css("ui_%s_font" % part)
        if weight:
            out.append("%s { font-weight: %d; }" % (sel, weight))
    out.append("%s button.fw-btn { min-width: 20px; min-height: 20px; padding: 0 3px; "
               "border: 1px solid %s; border-radius: 4px; }" % (w, d["border"]))
    out.append("%s button.fw-btn.on { background-color: rgba(255, 255, 255, 0.22); "
               "border-color: %s; }" % (w, d["icon_active"]))
    out.append("%s scrolledwindow, %s viewport { background: transparent; }" % (w, w))
    _css.load_from_data("\n".join(out).encode())


def _own_font(_layout, cell, model, it, *_):
    """Listedeki her font kendi yazisiyla gorunur."""
    family = model[it][1]
    if family:
        cell.set_property("family", family)
    else:
        cell.set_property("family-set", False)


class FontPicker(Gtk.MenuButton):
    """Font listesi: yalnizca gorunen satirlar cizilir, acilmadan kurulmaz."""

    def __init__(self, store, picked):
        super().__init__()
        self.store, self.picked, self._built = store, picked, False
        self.label = Gtk.Label(xalign=0, width_chars=22, max_width_chars=22,
                               ellipsize=Pango.EllipsizeMode.END)
        self.add(self.label)
        self.pop = Gtk.Popover()
        self.set_popover(self.pop)
        self.connect("toggled", self._build)

    def set_family(self, family):
        self.label.set_text(family)

    def _build(self, *_):
        if self._built or not self.get_active():
            return
        self._built = True
        tree = Gtk.TreeView(model=self.store, headers_visible=False)
        tree.set_activate_on_single_click(True)
        cell = Gtk.CellRendererText(ellipsize=Pango.EllipsizeMode.END)
        cell.set_fixed_size(-1, 30)
        column = Gtk.TreeViewColumn()
        column.set_sizing(Gtk.TreeViewColumnSizing.FIXED)
        column.set_fixed_width(280)
        column.pack_start(cell, True)
        column.add_attribute(cell, "text", 0)
        column.set_cell_data_func(cell, _own_font)
        tree.append_column(column)
        tree.set_fixed_height_mode(True)
        tree.connect("row-activated", self._activated)
        scroll = Gtk.ScrolledWindow()
        scroll.set_policy(Gtk.PolicyType.NEVER, Gtk.PolicyType.AUTOMATIC)
        scroll.set_overlay_scrolling(False)
        scroll.set_size_request(320, 300)
        scroll.add(tree)
        self.pop.add(scroll)
        scroll.show_all()

    def _activated(self, tree, path, _column):
        family = self.store[path][1]
        if not family:  # baslik satiri: ac / kapat
            if tree.row_expanded(path):
                tree.collapse_row(path)
            else:
                tree.expand_row(path, False)
            return
        self.set_family(family)
        self.pop.popdown()
        self.picked(family)


class Rows:
    def __init__(self, win, row):
        self.win, self.cfg, self._busy = win, saved(), False
        self.combos, self.spins, self.colors = {}, {}, {}
        app, system = families()
        self.store = Gtk.TreeStore(str, str)  # gorunen ad, font ailesi
        self.groups = []
        for key, fams in (("app_fonts", app), ("sys_fonts", system)):
            parent = self.store.append(None, [tr(key), ""])
            self.groups.append((key, parent))
            for f in fams:
                self.store.append(parent, [f, f])
        for p in PARTS:
            cb = FontPicker(self.store, lambda fam, part=p: self._set(part, "family", fam))
            sp = Gtk.SpinButton.new_with_range(8, 28, 1)
            col = colorpick.ColorButton(halign=Gtk.Align.START)
            self.combos[p], self.spins[p], self.colors[p] = cb, sp, col
            row(0, "ui_%s_font" % p, cb)
            row(0, "ui_%s_size" % p, sp)
            row(0, "ui_%s_color" % p, col)
        self.bg = colorpick.ColorButton(halign=Gtk.Align.START)
        row(0, "ui_win_bg", self.bg)
        self.hover = colorpick.ColorButton(halign=Gtk.Align.START)
        self.hover.set_use_alpha(True)
        row(0, "ui_win_hover", self.hover)
        self.line = colorpick.ColorButton(halign=Gtk.Align.START)
        row(0, "ui_win_line", self.line)
        self.top = colorpick.ColorButton(halign=Gtk.Align.START)
        row(0, "ui_win_top", self.top)
        self.accent = colorpick.ColorButton(halign=Gtk.Align.START)
        row(0, "ui_win_accent", self.accent)
        self.reset = Gtk.Button(halign=Gtk.Align.START)
        self.reset.connect("clicked", self._reset)
        win.wid["ui_reset"] = self.reset
        self._show()
        for p in PARTS:
            self.spins[p].connect("value-changed", self._size, p)
            self.colors[p].connect("color-set", self._color, p)
        self.bg.connect("color-set", self._color, "win", "bg")
        self.hover.connect("color-set", self._color, "win", "hover")
        self.line.connect("color-set", self._color, "win", "line")
        self.top.connect("color-set", self._color, "win", "top")
        self.accent.connect("color-set", self._color, "win", "accent")
        apply(self.cfg)

    def _show(self):
        self._busy = True
        for p in PARTS:
            c = self.cfg[p]
            self.combos[p].set_family(c["family"])
            self.spins[p].set_value(c["size"])
            rgba = Gdk.RGBA()
            if rgba.parse(c["color"] or theme.DEFAULT["row_text"]):
                self.colors[p].set_rgba(rgba)
        rgba = Gdk.RGBA()
        if rgba.parse(self.cfg["win"]["bg"] or theme.DEFAULT["bg"]):
            self.bg.set_rgba(rgba)
        rgba = Gdk.RGBA()
        if rgba.parse(self.cfg["win"]["hover"] or theme.DEFAULT["hover"]):
            self.hover.set_rgba(rgba)
        rgba = Gdk.RGBA()
        if rgba.parse(self.cfg["win"]["line"] or theme.DEFAULT["icon_active"]):
            self.line.set_rgba(rgba)
        rgba = Gdk.RGBA()
        if rgba.parse(self.cfg["win"]["top"] or "#3daee9"):
            self.top.set_rgba(rgba)
        rgba = Gdk.RGBA()
        if rgba.parse(self.cfg["win"]["accent"] or "#3daee9"):
            self.accent.set_rgba(rgba)
        self._busy = False

    def _set(self, part, key, value):
        if self._busy:
            return
        self.cfg[part][key] = value
        apply(self.cfg)
        GLib.idle_add(self.win._lock_width)

    def _size(self, sp, part):
        self._set(part, "size", int(sp.get_value()))

    def _color(self, btn, part, key="color"):
        c = btn.get_rgba()
        self._set(part, key, colorpick.to_css(c))

    def _reset(self, *_):
        self.cfg = {p: dict(DEFAULTS[p]) for p in PARTS}
        self.cfg["win"] = {"bg": "", "hover": "", "line": "", "top": "", "accent": ""}
        for p in PARTS:
            fontweight.values().pop("ui_%s_font" % p, None)
            fontweight.label(self.win.wbtns["ui_%s_font" % p], "ui_%s_font" % p)
        self._show()
        apply(self.cfg)
        GLib.idle_add(self.win._lock_width)

    def retr(self):
        for key, it in self.groups:
            self.store[it][0] = tr(key)
        self.reset.set_label(tr("reset"))

    def vals(self):
        return {p: dict(v) for p, v in self.cfg.items()}

    def save(self):
        skins.set_flag("ui_font", self.vals())
