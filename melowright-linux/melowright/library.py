"""Begenme ve playlist'e ekleme."""
import json
import os
import threading
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import GLib, Gdk, Gtk
from . import auth
from .common import BAR_HEIGHT
from .i18n import tr
from .paths import RECENT_FILE


class LibraryMixin:
    def _fetch_playlists(self):
        me = auth.api("GET", "/me")
        uid = me.get("id") if me else None
        out, off = [], 0
        while True:
            r = auth.api("GET", "/me/playlists", {"limit": 50, "offset": off})
            if not r:
                break
            for pl in r.get("items", []):
                if pl and (pl["owner"]["id"] == uid or pl.get("collaborative")):
                    out.append((pl["name"], pl["id"]))
            if not r.get("next"):
                break
            off += 50
        return out

    def _close_picker(self, *_):
        w, self.picker = self.picker, None
        if w:
            w.destroy()
        return False

    def _open_picker(self, *_):
        if self.picker:
            self._close_picker()
            return
        if not self._sp_id():
            return
        W, H = 260, 320
        w = Gtk.Window(type=Gtk.WindowType.TOPLEVEL)
        self._rgba(w)
        w.set_decorated(False)
        w.set_keep_above(True)
        w.set_skip_taskbar_hint(True)
        w.set_type_hint(Gdk.WindowTypeHint.UTILITY)
        w.set_default_size(W, H)
        self.picker = w
        self._pl_filter = ""

        vb = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        for m in ("start", "end", "top", "bottom"):
            getattr(vb, "set_margin_" + m)(8)
        w.add(vb)
        entry = Gtk.SearchEntry()
        entry.set_placeholder_text(tr("search_pl"))
        vb.pack_start(entry, False, False, 0)
        sc = Gtk.ScrolledWindow()
        sc.set_vexpand(True)
        lb = Gtk.ListBox()
        sc.add(lb)
        vb.pack_start(sc, True, True, 0)

        def match(row):
            return self._pl_filter in row.pl_name.lower()
        lb.set_filter_func(match)

        def on_changed(e):
            self._pl_filter = e.get_text().lower()
            lb.invalidate_filter()
        entry.connect("search-changed", on_changed)

        def fill(items):
            if self.picker is not w:
                return False
            for c in lb.get_children():
                lb.remove(c)
            for name, pid in self._sort_recent(items):
                row = Gtk.ListBoxRow()
                row.pl_name, row.pl_id = name, pid
                lbl = Gtk.Label(label=name, xalign=0)
                lbl.set_ellipsize(3)
                row.add(lbl)
                lb.add(row)
            lb.show_all()
            return False

        def on_activated(_lb, row):
            self._add_to(row.pl_id)
        lb.connect("row-activated", on_activated)

        def on_enter(_e):
            for row in lb.get_children():
                if match(row):
                    self._add_to(row.pl_id)
                    break
        entry.connect("activate", on_enter)

        def on_key(_w, ev):
            if ev.keyval == Gdk.KEY_Escape:
                self._close_picker()
            return False
        w.connect("key-press-event", on_key)
        w.connect("focus-out-event", self._close_picker)

        x, y, bw = self._geom()
        py = y - H - 6
        if py < 0:
            py = y + self.bar_h + 6
        w.move(max(x + bw - W, 0), py)
        w.show_all()
        w.present()
        entry.grab_focus()

        if self._playlists:
            fill(self._playlists)
        else:
            row = Gtk.ListBoxRow()
            row.pl_name, row.pl_id = "", None
            row.add(Gtk.Label(label=tr("loading"), xalign=0))
            lb.add(row)
            lb.show_all()

        def work():
            items = self._fetch_playlists()
            if items:
                self._playlists = items
            GLib.idle_add(fill, self._playlists)
        threading.Thread(target=work, daemon=True).start()

    def _add_to(self, pid):
        sid = self._sp_id()
        self._close_picker()
        if not sid or not pid:
            return
        uri = "spotify:track:" + sid

        def work():
            self._remember_playlist(pid)
            if self._playlist_has(pid, sid):
                GLib.idle_add(self._flash_plus, None)
                return
            r = auth.api("POST", "/playlists/%s/items" % pid, body={"uris": [uri]})
            if r is None:
                r = auth.api("POST", "/playlists/%s/tracks" % pid, body={"uris": [uri]})
            GLib.idle_add(self._flash_plus, r is not None)
        threading.Thread(target=work, daemon=True).start()

    def _flash_plus(self, ok):
        st = "dup" if ok is None else ("ok" if ok else "err")
        self.plus_btn.set_state(st)
        GLib.timeout_add(1500, lambda: self.plus_btn.set_state(None) or False)
        return False

    def _sort_recent(self, items):
        try:
            with open(RECENT_FILE) as f:
                rec = json.load(f)
        except Exception:
            rec = []
        rank = {pid: i for i, pid in enumerate(rec)}
        return sorted(items, key=lambda it: rank.get(it[1], len(rank)))

    def _remember_playlist(self, pid):
        try:
            with open(RECENT_FILE) as f:
                rec = json.load(f)
        except Exception:
            rec = []
        rec = [pid] + [x for x in rec if x != pid]
        try:
            os.makedirs(os.path.dirname(RECENT_FILE), exist_ok=True)
            with open(RECENT_FILE, "w") as f:
                json.dump(rec[:30], f)
        except OSError:
            pass

    def _playlist_has(self, pid, sid):
        for base in ("/playlists/%s/items", "/playlists/%s/tracks"):
            off, ok = 0, False
            while off < 10000:
                r = auth.api("GET", base % pid, {"limit": 100, "offset": off})
                if r is None:
                    break
                ok = True
                for it in r.get("items", []):
                    it = it or {}
                    t = it.get("item") or it.get("track") or {}
                    if t.get("id") == sid:
                        return True
                if not r.get("next"):
                    return False
                off += 100
            if ok:
                return False
        return False

    def _sp_id(self):
        t = self._track_id or ""
        pre = "/com/spotify/track/"
        return t[len(pre):] if t.startswith(pre) else None

    def _set_heart(self, liked):
        self._liked = liked
        self.heart_btn.set_state(liked)
        return False

    def _refresh_like(self):
        sid = self._sp_id()
        self._set_heart(False)
        if not sid:
            return

        def work():
            r = auth.api("GET", "/me/library/contains",
                                 {"uris": "spotify:track:" + sid})
            if r is None:
                r = auth.api("GET", "/me/tracks/contains", {"ids": sid})
            liked = bool(r and r[0])
            if sid == self._sp_id():
                GLib.idle_add(self._set_heart, liked)
        threading.Thread(target=work, daemon=True).start()

    def _toggle_like(self, *_):
        sid = self._sp_id()
        if not sid:
            return
        new = not self._liked
        self._set_heart(new)

        def work():
            m = "PUT" if new else "DELETE"
            r = auth.api(m, "/me/library", {"uris": "spotify:track:" + sid})
            if r is None:
                r = auth.api(m, "/me/tracks", body={"ids": [sid]})
            if r is None and sid == self._sp_id():
                GLib.idle_add(self._set_heart, not new)
        threading.Thread(target=work, daemon=True).start()
