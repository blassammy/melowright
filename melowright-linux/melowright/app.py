#!/usr/bin/env python3
"""melowright: always-on-top mini player bar for the Spotify desktop app.
Controls playback over MPRIS (D-Bus); uses the Spotify Web API for like/playlists.
Needs only python3-gi (GTK3)."""

import json
import os

import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk, Gdk, Gio, GLib
import sys
import threading
from . import auth
from .i18n import tr
from .paths import RECENT_FILE, CONFIG_FILE
from . import theme
from . import skins
from . import widgets
from .common import (
    BAR_WIDTH,
    BAR_HEIGHT,
    MINI_W,
    FADE_MS,
    MARGIN_RIGHT,
    MARGIN_BOTTOM,
    POLL_MS,
    NEXT_EDGE,
    EDGE,
    MAX_CHARS,
    BUS_NAME,
    OBJ_PATH,
    PLAYER_IFACE,
    _last_path,
    _save_last,
    _load_last)
from .buttons import ModeButton, DevButton, IconButton
from .geometry import GeometryMixin
from .player import PlayerMixin
from .library import LibraryMixin
from .source_window import SourceMixin


class SpotifyBar(GeometryMixin, PlayerMixin, LibraryMixin,
                 SourceMixin, Gtk.Window):
    def __init__(self):
        super().__init__()
        self._rgba(self)
        self.bus = Gio.bus_get_sync(Gio.BusType.SESSION, None)

        self.set_decorated(False)
        from . import strut
        self.set_keep_above(strut.on_top("top_bar"))
        self.set_skip_taskbar_hint(True)
        self.set_skip_pager_hint(True)
        self.set_resizable(True)
        self.set_size_request(120, BAR_HEIGHT)
        self.set_default_size(1, BAR_HEIGHT)
        strut.set_level(self, strut.on_top("top_bar"))
        self.stick()
        self.set_accept_focus(False)
        self._last_text = None
        self.saved_pos = self._load_pos()
        self.saved_right = self._load_right()
        self._target_w = None
        self.user_w = self._load_w()
        self._user_sized = False
        if self.user_w and self._width_mode() == "fixed":
            self.set_default_size(self.user_w, BAR_HEIGHT)
        self._dragged = False
        self._save_timer = None
        self.add_events(Gdk.EventMask.BUTTON_PRESS_MASK | Gdk.EventMask.POINTER_MOTION_MASK)
        self.connect("motion-notify-event", self._on_motion)
        self.connect("button-press-event", self._on_press)
        self.connect("configure-event", self._on_configure)
        self.add_events(Gdk.EventMask.ENTER_NOTIFY_MASK | Gdk.EventMask.LEAVE_NOTIFY_MASK)
        self.connect("enter-notify-event", self._on_enter)
        self.connect("leave-notify-event", self._on_leave)
        self.connect("window-state-event", self._on_state)
        import signal
        GLib.unix_signal_add(GLib.PRIORITY_DEFAULT, signal.SIGUSR1, self._on_usr1)

        self._css_provider = None
        self._base_theme = {}
        self._album_pal = None
        self._fade_src = None
        self._art_url = None
        self._art_retry = 0
        self._press = None
        self._mini = bool(skins.get_flag("mini", False))
        self._full_w = skins.get_flag("full_w")
        self.apply_theme(skins.load_selected())

        box = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=4)
        box.set_margin_start(16)
        box.set_margin_end(16)
        box.set_margin_top(32)
        self._box = box
        box.set_margin_bottom(12)
        overlay = Gtk.Overlay()
        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        body.get_style_context().add_class("barbody")
        body.set_margin_top(0)
        box.set_margin_top(4)
        body.pack_start(box, True, True, 0)
        self._body = body
        self.get_style_context().add_class("mainbar")
        overlay.add(body)
        self.connect("size-allocate", lambda *_: self._shape())
        self.progress = Gtk.Scale.new_with_range(Gtk.Orientation.HORIZONTAL, 0, 1, 1)
        self.progress.set_draw_value(False)
        self.progress.set_can_focus(False)
        self.progress.set_valign(Gtk.Align.END)
        self.progress.set_halign(Gtk.Align.FILL)
        self.progress.set_margin_start(46)
        self.progress.set_margin_end(46)
        self.progress.set_margin_bottom(3)
        self.progress.connect("button-press-event", self._on_seek_press)
        self.progress.connect("button-release-event", self._on_seek_release)
        overlay.add_overlay(self.progress)
        _tcp = Gtk.CssProvider()
        _tcp.load_from_data(b".timelbl{font-size:9px;background:none}")
        Gtk.StyleContext.add_provider_for_screen(
            Gdk.Screen.get_default(), _tcp, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 1)
        self.time_cur = Gtk.Label(label="")
        self.time_len = Gtk.Label(label="")
        for _lb, _al, _mg in ((self.time_cur, Gtk.Align.START, "start"),
                              (self.time_len, Gtk.Align.END, "end")):
            _lb.get_style_context().add_class("timelbl")
            _lb.set_valign(Gtk.Align.END)
            _lb.set_halign(_al)
            _lb.set_margin_bottom(0)
            if _mg == "start":
                _lb.set_margin_start(14)
            else:
                _lb.set_margin_end(14)
            overlay.add_overlay(_lb)
            _lb.set_can_focus(False)
        self.progress.connect("value-changed", self._on_progress_changed)
        tools = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=2)
        tools.set_valign(Gtk.Align.CENTER)
        tools.set_margin_start(6)
        row1 = Gtk.Box(spacing=2)
        row2 = Gtk.Box(spacing=2)
        row2.set_halign(Gtk.Align.END)
        self._strip_texts = []
        for key, glyph, cb in (
                ("settings", "\u2699", lambda *_: self.open_settings()),
                ("lyrics", "\u266b", lambda *_: self.open_lyrics()),
                ("pick_music", "\u2630", lambda *_: self._source_menu())):
            b = Gtk.Button(label=glyph)
            b.get_style_context().add_class("mindot")
            b.set_can_focus(False)
            b.set_tooltip_text(tr(key))
            b.connect("clicked", cb)
            row1.pack_start(b, False, False, 0)
            self._strip_texts.append(b)
        down = Gtk.Button(label="\u25be")
        down.get_style_context().add_class("mindot")
        down.set_can_focus(False)
        down.set_tooltip_text(tr("to_panel"))
        down.connect("clicked", self._to_panel)
        self._down_btn = down
        close = Gtk.Button()
        close.get_style_context().add_class("closedot")
        close.set_can_focus(False)
        close.set_valign(Gtk.Align.CENTER)
        close.set_tooltip_text(tr("hide"))
        close.connect("clicked", self._dismiss)
        self._close_dot = close
        row2.pack_start(down, False, False, 0)
        row2.pack_start(close, False, False, 0)
        tools.pack_start(row1, False, False, 0)
        tools.pack_start(row2, False, False, 0)
        self._tools = tools
        self._strip = tools
        cp = Gtk.CssProvider()
        cp.load_from_data(b".closedot{background:#e5484d;background-image:none;border:none;border-radius:50%;min-width:11px;min-height:11px;padding:0;box-shadow:none}"
            b".mindot{background:transparent;background-image:none;border:none;min-width:12px;min-height:12px;padding:0 2px;box-shadow:none;font-size:12px}")
        Gtk.StyleContext.add_provider_for_screen(Gdk.Screen.get_default(), cp, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 1)
        self.add(overlay)
        self._seeking = False
        self._length = 0
        from . import progfill
        progfill.setup(self)

        text = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        text.set_valign(Gtk.Align.CENTER)
        self.title = widgets.Marquee("title", MAX_CHARS)
        self.artist = widgets.Marquee("artist", MAX_CHARS)
        text.pack_start(self.title, False, False, 0)
        text.pack_start(self.artist, False, False, 0)
        box.pack_start(text, False, False, 0)
        self.cover = widgets.Cover()
        self.cover.set_valign(Gtk.Align.CENTER)
        self.cover.set_no_show_all(True)
        box.pack_start(self.cover, False, False, 0)

        self.prev_btn = self._button("media-skip-backward-symbolic", tr("prev"))
        self.play_btn = self._button("media-playback-start-symbolic", tr("playpause"))
        self.next_btn = self._button("media-skip-forward-symbolic", tr("next"))
        self.prev_btn.connect("clicked", lambda *_: self._call("Previous"))
        self.play_btn.connect("clicked", lambda *_: self._call("PlayPause"))
        self.next_btn.connect("clicked", lambda *_: self._call("Next"))
        self._shuffle = False
        self._loop = "None"
        self.shuffle_btn = ModeButton("shuffle")
        self.loop_btn = ModeButton("loop")
        self.shuffle_btn.set_tooltip_text(tr("shuffle"))
        self.loop_btn.set_tooltip_text(tr("loop_off"))
        self.shuffle_btn.connect("clicked", self._toggle_shuffle)
        self.loop_btn.connect("clicked", self._cycle_loop)
        self._track_id = None
        self._liked = False
        self.heart_btn = IconButton("heart")
        self.heart_btn.set_tooltip_text(tr("like"))
        self.heart_btn.connect("clicked", self._toggle_like)
        self.plus_btn = IconButton("plus")
        self.plus_btn.set_tooltip_text(tr("add_pl"))
        self.plus_btn.connect("clicked", self._open_picker)
        self.picker = None
        self._playlists = []
        self.heart_btn.set_margin_start(14)
        self.plus_btn.set_margin_start(10)
        for b in (self.heart_btn, self.plus_btn):
            b.set_valign(Gtk.Align.CENTER)
            box.pack_start(b, False, False, 0)
        spacer = Gtk.Box()
        box.pack_start(spacer, True, True, 0)
        self._spacer = spacer
        self._devtype = (_load_last() or {}).get("type") or "Computer"
        self.dev_btn = DevButton()
        self.dev_btn.set_kind("pc" if self._devtype == "Computer" else "phone")
        self.dev_btn.set_valign(Gtk.Align.CENTER)
        self.dev_btn.connect("clicked", self._switch_dev)
        box.pack_start(self.dev_btn, False, False, 0)
        box.reorder_child(self.dev_btn, 0)
        self.dev_btn.set_margin_end(12)  # sol bosluk (16) ile esitlemek icin: 4 + 12
        self._align_pending = False
        self.dev_btn.connect("size-allocate", self._queue_align)
        self.time_cur.connect("size-allocate", self._queue_align)
        self.title.connect("size-allocate", self._queue_align)
        self.time_len.connect("size-allocate", self._queue_align)
        self.loop_btn.connect("size-allocate", self._queue_align)
        self.next_btn.connect("size-allocate", self._queue_align)
        self._volblock = False
        self._voltime = 0
        self._volsrc = None
        self.vol = Gtk.Scale.new_with_range(Gtk.Orientation.HORIZONTAL, 0, 100, 1)
        self.vol.set_draw_value(False)
        self.vol.set_size_request(70, -1)
        self.vol.set_valign(Gtk.Align.CENTER)
        self.vol.set_tooltip_text(tr("volume"))
        self.vol.connect("value-changed", self._on_vol)
        box.pack_start(self.vol, False, False, 6)
        box.reorder_child(self.vol, box.get_children().index(self.plus_btn) + 1)
        from . import slim
        slim.setup(self, box)
        from . import lyrics_window
        self.lyr_inline = lyrics_window.InlineLyrics(self)
        box.pack_start(self.lyr_inline, True, True, 8)
        from . import bounce
        bounce.setup((self.shuffle_btn, self.prev_btn, self.play_btn,
                      self.next_btn, self.loop_btn))
        self._apply_gap()
        for b in (self.shuffle_btn, self.prev_btn, self.play_btn,
                  self.next_btn, self.loop_btn):
            b.set_valign(Gtk.Align.CENTER)
            box.pack_start(b, False, False, 0)

        from . import barorder
        barorder.apply(self, box)
        box.pack_end(self._tools, False, False, 0)
        self._full_widgets = (text, self.heart_btn, self.plus_btn, spacer, self.dev_btn,
                              self.vol, self.shuffle_btn, self.prev_btn, self.next_btn,
                              self.loop_btn, self.progress, self._tools)
        if self._mini:
            self._apply_mini()
            self.set_default_size(MINI_W, BAR_HEIGHT)
        self._apply_oneline()
        self._place()
        GLib.timeout_add(POLL_MS, self._tick)
        self._tick()

    def _update_art(self, meta):
        import time
        url = str(meta.get("mpris:artUrl") or "")
        url = url.replace("https://open.spotify.com/image/", "https://i.scdn.co/image/")
        if not url.startswith("https://") or url == self._art_url or time.time() < self._art_retry:
            return
        self._art_url = url
        widgets.fetch(url, self._art_done)

    def _art_done(self, url, pix):
        import time
        if url != self._art_url:
            return
        if pix is None:
            self._art_url = None
            self._art_retry = time.time() + 30
            return
        self.cover.set_pixbuf(pix)
        self._fade_album(widgets.palette(widgets.dominant(pix)))

    def _fade_album(self, target):
        if self._fade_src:
            GLib.source_remove(self._fade_src)
            self._fade_src = None
        if self._base_theme.get("name") != "album":
            self._album_pal = target
            self._lyr_redraw()
            return
        start = dict(theme.current)
        t0 = GLib.get_monotonic_time()

        def step():
            t = min((GLib.get_monotonic_time() - t0) / 1e3 / FADE_MS, 1.0)
            ease = t * t * (3 - 2 * t)
            self._album_pal = widgets.mix(start, target, ease)
            self.apply_theme()
            if t >= 1.0:
                self._fade_src = None
                return False
            return True
        self._fade_src = GLib.timeout_add(40, step)

    def _apply_mini(self):
        on = self._mini
        for w in self._full_widgets:
            w.set_no_show_all(on)
            if on:
                w.hide()
            else:
                w.show_all()
        for w in self._strip_texts:
            w.set_visible(not on)
        self.cover.set_no_show_all(not on)
        self.cover.set_visible(on)
        self._box.set_halign(Gtk.Align.CENTER if on else Gtk.Align.FILL)
        self._apply_oneline()


    def _apply_gap(self):
        from . import rows
        split = rows.split(self)
        gap = int(theme.current["btn_gap"])
        names = ["prev_btn", "play_btn", "next_btn", "loop_btn"]
        if split:
            names += ["shuffle_btn", "plus_btn", "vol", "_vol_btn"]
        for name in names:
            b = getattr(self, name, None)
            if b:
                b.set_margin_start(gap)
        if split:
            first = (("heart_btn", 0),)
        else:
            first = (("heart_btn", 14), ("plus_btn", 10), ("shuffle_btn", 0),
                     ("vol", 0), ("_vol_btn", 0))
        for name, margin in first:
            b = getattr(self, name, None)
            if b:
                b.set_margin_start(margin)

    def apply_theme(self, t=None):
        """Temayi (yeniden) uygula; ayar penceresi canli onizleme icin cagirir."""
        if t is not None:
            self._base_theme = dict(t)
        d = dict(self._base_theme)
        if d.get("name") == "album" and self._album_pal:
            d.update(self._album_pal)
            d.update({k: v for k, v in self._base_theme.items()
                      if k != "name" and v != theme.DEFAULT.get(k)})
        theme.set_theme(d)
        self._apply_gap()
        scr = Gdk.Screen.get_default()
        if self._css_provider is not None:
            Gtk.StyleContext.remove_provider_for_screen(scr, self._css_provider)
        p = Gtk.CssProvider()
        p.load_from_data(theme.build_css().encode())
        Gtk.StyleContext.add_provider_for_screen(
            scr, p, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)
        self._css_provider = p
        if hasattr(self, "progress"):
            from . import progfill
            progfill.update(self)
        for w in (getattr(self, "title", None), getattr(self, "artist", None)):
            if isinstance(w, widgets.Marquee):
                w.refresh()
        self.queue_draw()
        self._lyr_redraw()
        from . import barsize
        barsize.changed(self)

    def _lyr_redraw(self):
        ly = getattr(self, "lyrics", None)
        if ly:
            ly.area.queue_draw()

    def _source_menu(self):
        if getattr(self, "_src", None):
            self._src.present()
            return
        self._open_source("playlists")

    def _popup_menu(self, event):
        menu = Gtk.Menu()
        item = Gtk.MenuItem(label=tr("settings"))
        item.connect("activate", lambda *_: self.open_settings())
        menu.append(item)
        src = Gtk.MenuItem(label=tr("pick_music"))
        src.connect("activate", lambda *_: self._source_menu())
        menu.append(src)
        menu.append(Gtk.SeparatorMenuItem())
        quit_item = Gtk.MenuItem(label=tr("quit"))
        quit_item.connect("activate", lambda *_: Gtk.main_quit())
        menu.append(quit_item)
        menu.show_all()
        self._menu = menu
        menu.popup_at_pointer(event)

    def open_settings(self, tab=None):
        win = getattr(self, "settings_win", None)
        if win:
            win.present()
        else:
            from . import settings_window
            win = self.settings_win = settings_window.SettingsWindow(self)
            self._pin_strip(win)
            win.show_all()
        if tab:
            win.book.set_current_page(win.book.page_num(win.pages[tab]))

    def _lyr(self):
        if getattr(self, "lyrics", None) is None:
            from . import lyrics_window
            self.lyrics = lyrics_window.LyricsBar(self)
        return self.lyrics

    def open_lyrics(self):
        self.open_settings("lyrics")

    def _lyr_update(self, pos_ms, title, artist, length_ms):
        try:
            self._lyr().update(pos_ms, title, artist, length_ms)
        except Exception as e:
            import sys
            print("lyrics:", e, file=sys.stderr)

    def _lyr_hide(self):
        self.cmp_set_nl(True)
        if getattr(self, "lyrics", None) is not None:
            self.lyrics.hide()

    def retranslate(self):
        for b, key in zip(self._strip_texts, ("settings", "lyrics", "pick_music")):
            b.set_tooltip_text(tr(key))
        for b, key in ((self._close_dot, "hide"), (self._down_btn, "to_panel"),
                       (self.prev_btn, "prev"), (self.play_btn, "playpause"),
                       (self.next_btn, "next"), (self.vol, "volume")):
            b.set_tooltip_text(tr(key))
        self.shuffle_btn.set_tooltip_text(tr("shuffle"))
        self.loop_btn.set_tooltip_text(tr("loop_off"))
        self.heart_btn.set_tooltip_text(tr("like"))
        self.plus_btn.set_tooltip_text(tr("add_pl"))
        try:
            self._show_shuffle(self._shuffle)
            self._show_loop(self._loop)
        except Exception:
            pass

    def _rgba(self, win):
        scr = win.get_screen()
        vis = scr.get_rgba_visual()
        if vis is not None and scr.is_composited():
            win.set_visual(vis)

    def _button(self, icon, tip):
        btn = Gtk.Button()
        btn.set_image(Gtk.Image.new_from_icon_name(icon, Gtk.IconSize.BUTTON))
        btn.set_tooltip_text(tip)
        btn.set_relief(Gtk.ReliefStyle.NONE)
        btn.set_can_focus(False)
        return btn


    _hg = False
    _dismissed = False
    _force_until = 0
    _busy = False


    def _pin_strip(self, win):
        if not hasattr(self, "_pins"):
            self._pins = set()

        def on_map(w):
            self._pins.add(w)
            self._on_enter(self, None)

        def on_gone(w):
            self._pins.discard(w)
            GLib.timeout_add(100, self._unpin_check)

        win.connect("map", on_map)
        win.connect("unmap", on_gone)
        win.connect("destroy", on_gone)

    def _unpin_check(self):
        gdkwin = self.get_window()
        if self._pins or not gdkwin:
            return False
        pointer = Gdk.Display.get_default().get_default_seat().get_pointer()
        _, x, y, _ = gdkwin.get_device_position(pointer)
        if not (self._pl <= x < gdkwin.get_width() - self._pr
                and 0 <= y < gdkwin.get_height()):
            from types import SimpleNamespace
            self._on_leave(self, SimpleNamespace(detail=Gdk.NotifyType.ANCESTOR))
        return False

    def _shape(self):
        import cairo
        al = self.get_allocation()
        top = 0
        self.input_shape_combine_region(cairo.Region(
            cairo.RectangleInt(self._pl, top, max(al.width - self._pl - self._pr, 1),
                               max(al.height - top, 1))))

    def _set_strip(self, on):
        pass

    def _on_enter(self, w, e):
        return False

    def _on_leave(self, w, e):
        return False

    def apply_levels(self):
        from . import strut
        self._busy = True
        strut.set_level(self, strut.on_top("top_bar"))
        self._place()
        ly = getattr(self, "lyrics", None)
        if ly:
            strut.set_level(ly, strut.on_top("top_lyrics"))
            ly._geo = None
        if getattr(self, "_ctrl", None):
            strut.set_level(self._ctrl, strut.on_top("top_bar"))
        GLib.timeout_add(800, self._unbusy)

    def _top_mode(self):
        from . import strut
        strut.set_level(self, strut.on_top("top_bar"))
        self.set_skip_taskbar_hint(True)

    def _show_bar(self):
        self._top_mode()
        self.show_all()
        self._place()
        from . import strut
        self.set_keep_above(strut.on_top("top_bar"))

    def _dismiss(self, *_):
        self._dismissed = True
        self.hide()

    def _unbusy(self):
        self._busy = False
        return False

    def _to_panel(self, *_):
        self._busy = True
        self.hide()
        self.set_keep_above(False)
        self.set_type_hint(Gdk.WindowTypeHint.NORMAL)
        self.set_skip_taskbar_hint(False)
        self.show_all()
        self.iconify()
        GLib.timeout_add(800, self._unbusy)

    def _restore_top(self):
        self._busy = True
        self.hide()
        self._show_bar()
        GLib.timeout_add(800, self._unbusy)
        return False

    def _on_state(self, w, e):
        if (not self._busy and e.changed_mask & Gdk.WindowState.ICONIFIED
                and not e.new_window_state & Gdk.WindowState.ICONIFIED):
            GLib.idle_add(self._restore_top)
        return False

    def _on_usr1(self):
        self.launch_play()
        return True

    def launch_play(self):
        import time, threading
        self._dismissed = False
        self._force_until = time.time() + 90
        self._wt = 0
        if not self.get_visible():
            self._show_bar()
        threading.Thread(target=self._resume, daemon=True).start()


    def _queue_align(self, *_):
        if not self._align_pending:
            self._align_pending = True
            GLib.idle_add(self._align_time)

    def _align_time(self):
        self._align_pending = False
        from . import rows
        if self._slim() or rows.split(self):
            return False
        try:
            ta = self.title.get_allocation()
            if ta.width > 1 and self.title.get_visible():
                tp = self.title.translate_coordinates(self.get_child(), 0, 0)
                if tp is not None:
                    tx = max(int(tp[0]), 0)
                    if tx != self.progress.get_margin_start():
                        self.progress.set_margin_start(tx)
        except Exception:
            pass
        try:
            ov = self.get_child()
            la_ = self.loop_btn.get_allocation()
            da = self.dev_btn.get_allocation()
            if la_.width > 1 and da.width > 1 and self.loop_btn.get_visible():
                ow = ov.get_allocated_width()
                lp = self.loop_btn.translate_coordinates(ov, 0, 0)
                np_ = self.next_btn.translate_coordinates(ov, 0, 0)
                if lp and np_:
                    # cubugun gorunen ucu, "sonraki" ikonunun sag kenarinda bitsin
                    edge = np_[0] + self.next_btn.get_allocated_width() / 2.0 + NEXT_EDGE
                    rr = self.progress.get_range_rect()
                    inset = 0
                    if rr.width > 1:
                        inset = max(self.progress.get_allocated_width() - rr.x - rr.width, 0)
                    em = max(int(round(ow - edge - inset)), 0)
                    if em != self.progress.get_margin_end():
                        self.progress.set_margin_end(em)
                    tl = self.time_len.get_allocation()
                    if tl.width > 1:
                        tlp = self.time_len.translate_coordinates(ov, 0, 0)
                        if tlp:
                            d = (lp[0] + la_.width / 2.0) - (tlp[0] + tl.width / 2.0)
                            if abs(d) >= 1:
                                self.time_len.set_margin_end(
                                    max(int(self.time_len.get_margin_end() - round(d)), 0))
        except Exception:
            pass
        try:
            a = self.dev_btn.get_allocation()
            if a.width <= 1 or not self.dev_btn.get_visible():
                return False
            pt = self.dev_btn.translate_coordinates(self.get_child(), 0, 0)
            if pt is None:
                return False
            la = self.time_cur.get_allocation()
            if la.width <= 1:
                return False
            lp = self.time_cur.translate_coordinates(self.get_child(), 0, 0)
            if lp is None:
                return False
            delta = (pt[0] + a.width / 2.0) - (lp[0] + la.width / 2.0)
            if abs(delta) >= 1:
                m = max(int(self.time_cur.get_margin_start() + round(delta)), 0)
                self.time_cur.set_margin_start(m)
        except Exception:
            pass
        return False

    @staticmethod
    def _fmt_time(us):
        s = max(int(us // 1000000), 0)
        h, r = divmod(s, 3600)
        m, sec = divmod(r, 60)
        return "%d:%02d:%02d" % (h, m, sec) if h else "%d:%02d" % (m, sec)

    def _update_time(self, pos, length):
        try:
            if length > 0:
                self.time_cur.set_text(self._fmt_time(pos))
                self.time_len.set_text(self._fmt_time(length))
                if self._slim():
                    self.progress.set_tooltip_text("%s / %s" % (self._fmt_time(pos), self._fmt_time(length)))
            else:
                self.time_cur.set_text("")
                self.time_len.set_text("")
            c = self.title.get_style_context().get_color(Gtk.StateFlags.NORMAL)
            c.alpha = 0.7
            for lb in (self.time_cur, self.time_len):
                lb.override_color(Gtk.StateFlags.NORMAL, c)
        except Exception:
            pass

    def _on_progress_changed(self, widget):
        if getattr(self, "_seeking", False):
            self._update_time(widget.get_value(), getattr(self, "_length", 0))

    def _on_seek_press(self, *_):
        self._seeking = True
        return False

    def _on_seek_release(self, widget, event):
        pos = int(widget.get_value())
        self._seeking = False
        self._seek_to(pos)
        return False


    def _show_shuffle(self, on):
        self._shuffle = on
        self.shuffle_btn.update(on)
        self.shuffle_btn.set_tooltip_text(tr("shuffle_on") if on else tr("shuffle_off"))

    def _show_loop(self, mode):
        self._loop = mode
        self.loop_btn.update(mode != "None", mode)
        tips = {"None": tr("loop_off"), "Playlist": tr("loop_pl"),
                "Track": tr("loop_track")}
        self.loop_btn.set_tooltip_text(tips.get(mode, tr("loop_off")))

    def _toggle_shuffle(self, *_):
        new = not self._shuffle
        self._show_shuffle(new)
        self._set_prop("Shuffle", GLib.Variant("b", new))

    def _cycle_loop(self, *_):
        order = ["None", "Playlist", "Track"]
        cur = self._loop if self._loop in order else "None"
        new = order[(order.index(cur) + 1) % 3]
        self._show_loop(new)
        self._set_prop("LoopStatus", GLib.Variant("s", new))

    def _tick(self):
        try:
            from . import strut
            strut.update(self)
        except Exception as e:
            print("strut:", e, file=sys.stderr)
        state = self._get_state()
        if not state or state.get("PlaybackStatus") not in ("Playing", "Paused"):
            self._lyr_hide()
            import time
            if time.time() < self._force_until:
                self._dismissed = False
            if not self._dismissed and not self._busy and not self.get_visible():
                self._show_bar()
            if not getattr(self, "_idle_shown", False):
                self._idle_shown = True
                import json, os
                try:
                    t, a = json.load(open(os.path.expanduser("~/.config/melowright/last_track.json")))
                except Exception:
                    t, a = tr("nothing"), ""
                self._last_text = (t, a)
                self.title.set_text(t)
                self.artist.set_text(a)
            return True
        self._idle_shown = False
        if self._dismissed:
            self._lyr_hide()
            return True
        if not self.get_visible() and not self._busy:
            self._show_bar()

        meta = state.get("Metadata", {})
        self._update_art(meta)
        tid = str(meta.get("mpris:trackid", ""))
        if tid != self._track_id:
            self._track_id = tid
            self._refresh_like()
        try:
            length = int(meta.get("mpris:length", 0) or 0)
            pos = int(state.get("Position", 0) or 0)
        except (TypeError, ValueError):
            length, pos = 0, 0
        self._length = length
        if not self._seeking:
            self.progress.set_range(0, max(length, 1))
            self.progress.set_value(min(max(pos, 0), max(length, 1)))
        self.progress.set_sensitive(length > 0)
        if not self._seeking:
            self._update_time(pos, length)
        new_title = meta.get("xesam:title") or tr("unknown")
        artists = meta.get("xesam:artist", [])
        new_artist = ", ".join(artists) if artists else ""
        self._playing = state["PlaybackStatus"] == "Playing"
        self._lyr_update(pos // 1000, new_title, artists[0] if artists else "", length // 1000)
        if (new_title, new_artist) != self._last_text:
            self._last_text = (new_title, new_artist)
            try:
                import json, os
                json.dump([new_title, new_artist], open(os.path.expanduser("~/.config/melowright/last_track.json"), "w"))
            except Exception:
                pass
            self.title.set_text(new_title)
            self.artist.set_text(new_artist)
            self._refit()

        icon = ("media-playback-pause-symbolic"
                if state["PlaybackStatus"] == "Playing"
                else "media-playback-start-symbolic")
        self.play_btn.set_image(Gtk.Image.new_from_icon_name(icon, Gtk.IconSize.BUTTON))
        from . import barsize
        barsize.icon(self.play_btn)
        sh = bool(state.get("Shuffle", False))
        if sh != self._shuffle:
            self._show_shuffle(sh)
        lp = str(state.get("LoopStatus", "None"))
        if lp != self._loop:
            self._show_loop(lp)

        if not self.get_visible():
            self._show_bar()
        return True


def _signal_running():
    import os, signal
    rt = os.environ.get("XDG_RUNTIME_DIR") or "/tmp"
    try:
        pid = int(open(os.path.join(rt, "melowright-%d.lock" % os.getuid())).read().strip())
        os.kill(pid, signal.SIGUSR1)
    except Exception as e:
        print("signal failed", e)


def _single_instance():
    """Returns an open lock file object, or None if another instance is running."""
    import fcntl
    rt = os.environ.get("XDG_RUNTIME_DIR") or "/tmp"
    f = open(os.path.join(rt, "melowright-%d.lock" % os.getuid()), "a+")
    try:
        fcntl.flock(f, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        f.close()
        return None
    f.seek(0)
    f.truncate()
    f.write(str(os.getpid()))
    f.flush()
    return f


def main():
    play = "--play" in sys.argv
    lock = _single_instance()
    if lock is None:
        if play:
            _signal_running()
        else:
            print("melowright is already running.")
        return 0
    from . import uifont
    uifont.sync()
    from . import setup
    if not setup.run():
        return 0
    win = SpotifyBar()
    win.connect("destroy", Gtk.main_quit)
    if play:
        GLib.idle_add(win.launch_play)
    Gtk.main()
    lock.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
