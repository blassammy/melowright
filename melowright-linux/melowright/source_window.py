"""Muzik sec penceresi."""
import threading
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import GLib, Gdk, Gtk
from .common import _load_last
from .i18n import tr


class SourceMixin:
    def _close_src(self, *_):
        w = getattr(self, "_src", None)
        self._src = None
        if w:
            w.destroy()

    def _play_ctx(self, uri, track=False, offset=None):
        from . import auth
        def work():
            d = auth.api("GET", "/me/player")
            params = None
            if not (d and d.get("device")):
                last = _load_last()
                if last and last.get("id"):
                    params = {"device_id": last["id"]}
            body = {"uris": [uri]} if track else {"context_uri": uri}
            if offset is not None:
                body["offset"] = {"position": offset}
            auth.api("PUT", "/me/player/play", params, body)
            self._wt = 0
        threading.Thread(target=work, daemon=True).start()

    _PL_CACHE = "~/.cache/melowright/playlists.json"

    def _pl_read(self):
        import json, os
        try:
            with open(os.path.expanduser(self._PL_CACHE), encoding="utf-8") as f:
                return [(str(n), str(u), bool(m)) for n, u, m in json.load(f)]
        except Exception:
            return []

    def _pl_write(self, items):
        import json, os
        try:
            path = os.path.expanduser(self._PL_CACHE)
            os.makedirs(os.path.dirname(path), exist_ok=True)
            tmp = f"{path}.{threading.get_ident()}.tmp"
            with open(tmp, "w", encoding="utf-8") as f:
                json.dump(items, f)
            os.replace(tmp, path)
        except Exception:
            pass

    def _src_fetch(self, kind, emit=None):
        if kind == "tracks":
            from . import auth
            d = auth.api("GET", "/me/top/tracks", {"limit": 30, "time_range": "short_term"}) or {}
            return [(x["name"] + " - " + ", ".join(r["name"] for r in x["artists"]), x["uri"])
                    for x in d.get("items") or [] if x]
        if kind == "artists":
            from . import auth
            d = auth.api("GET", "/me/top/artists", {"limit": 20, "time_range": "short_term"}) or {}
            top = [(x["name"], x["uri"]) for x in d.get("items") or [] if x]
            if top:
                return top
        from . import auth
        out = []
        if kind == "playlists":
            me = (auth.api("GET", "/me") or {}).get("id")
            d0 = auth.api("GET", "/me/playlists", {"limit": 50, "offset": 0}) or {}
            first = d0.get("items") or []
            total = d0.get("total") or len(first)
            import concurrent.futures as _cf

            def _rows(its):
                return [(x["name"], x["uri"],
                         (x.get("owner") or {}).get("id") == me or bool(x.get("collaborative")))
                        for x in its if x]
            out += _rows(first)
            if emit and out:
                emit(list(out))

            def _pg(off):
                r = auth.api("GET", "/me/playlists", {"limit": 50, "offset": off})
                if not r:
                    raise RuntimeError("playlist sayfası alınamadı")
                return off, r.get("items") or []
            offs = list(range(50, min(total, 2000), 50))
            if offs:
                with _cf.ThreadPoolExecutor(4) as ex:
                    for off, its in ex.map(_pg, offs):
                        rows = _rows(its)
                        out += rows
                        if emit and rows:
                            emit(rows)
        elif kind == "albums":
            d = auth.api("GET", "/me/top/tracks", {"limit": 50, "time_range": "short_term"}) or {}
            score = {}
            for rank, t in enumerate(d.get("items") or []):
                a = (t or {}).get("album") or {}
                if a.get("album_type") == "single" or not a.get("uri"):
                    continue
                name = a["name"] + " - " + ", ".join(r["name"] for r in a["artists"])
                e = score.setdefault(a["uri"], [0, rank, name])
                e[0] += 1
            ranked = sorted(score.items(), key=lambda kv: (-kv[1][0], kv[1][1]))
            top = [(v[2], uri) for uri, v in ranked[:20]]
            topuris = {u for _n, u in top}
            out = list(top)
            if emit and top:
                emit(list(top))
            for off in range(0, 400, 50):
                d = auth.api("GET", "/me/albums", {"limit": 50, "offset": off}) or {}
                its = d.get("items") or []
                rows = []
                for x in its:
                    a = x["album"]
                    if a["uri"] in topuris:
                        continue
                    rows.append((a["name"] + " - " + ", ".join(r["name"] for r in a["artists"]), a["uri"]))
                out += rows
                if emit and rows:
                    emit(rows)
                if len(its) < 50:
                    break
        else:
            d = auth.api("GET", "/me/top/artists", {"limit": 50, "time_range": "long_term"}) or {}
            out = [(x["name"], x["uri"]) for x in d.get("items", [])]
        return out

    def _src_search(self, kind, q):
        from . import auth
        t = {"albums": "album", "tracks": "track"}.get(kind, "artist")
        d = auth.api("GET", "/search", {"q": q, "type": t, "limit": 10}) or {}
        its = (d.get(t + "s") or {}).get("items") or []
        if t in ("album", "track"):
            return [(x["name"] + " - " + ", ".join(r["name"] for r in x["artists"]), x["uri"]) for x in its if x]
        return [(x["name"], x["uri"]) for x in its if x]

    def _open_source(self, kind):
        self._close_src()
        w = Gtk.Window(type=Gtk.WindowType.TOPLEVEL)
        self._rgba(w)
        w.set_title(tr("pick_music").lstrip("♫ "))
        self._pin_strip(w)
        w.set_keep_above(True)
        w.set_position(Gtk.WindowPosition.CENTER)
        w.set_decorated(False)
        w.add_events(Gdk.EventMask.BUTTON_PRESS_MASK)
        w.connect("button-press-event", lambda _w, ev: (w.begin_move_drag(
            ev.button, int(ev.x_root), int(ev.y_root), ev.time) if ev.button == 1 else None) and False)
        w.set_default_size(300, 380)
        w.connect("destroy", lambda *_: setattr(self, "_src", None) if self._src is w else None)
        self._src = w
        flt = {"q": ""}
        cache = {}
        hints = {k: tr("hint_" + k) for k in ("playlists", "albums", "artists", "tracks")}
        vb = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        for m in ("start", "end", "top", "bottom"):
            getattr(vb, "set_margin_" + m)(8)
        w.add(vb)
        tabs = Gtk.Box(spacing=12)
        radios = []
        first = None
        for k, l in [(k, tr("tab_" + k)) for k in ("playlists", "albums", "artists", "tracks")]:
            r = Gtk.RadioButton.new_with_label_from_widget(first, l)
            first = first or r
            r.set_active(k == kind)
            tabs.pack_start(r, False, False, 0)
            radios.append((r, k))
        x = Gtk.Button(label="\u2715")
        x.set_relief(Gtk.ReliefStyle.NONE)
        x.connect("clicked", lambda *_: self._close_src())
        tabs.pack_end(x, False, False, 0)
        vb.pack_start(tabs, False, False, 0)
        from . import i18n as _i18n
        _tr = _i18n.get_lang() == "tr"
        scope = {"v": "mine"}
        scope_box = Gtk.Box(spacing=12)
        scope_box.set_no_show_all(True)
        _r_mine = Gtk.RadioButton.new_with_label_from_widget(
            None, "Benim playlistlerim" if _tr else "My playlists")
        _r_fol = Gtk.RadioButton.new_with_label_from_widget(
            _r_mine, "Takip ettiklerim" if _tr else "Followed")
        for _b in (_r_mine, _r_fol):
            _b.set_mode(False)
            _b.get_style_context().add_class("scopebtn")
        scope_box.set_spacing(6)
        scope_box.pack_start(_r_mine, False, False, 0)
        scope_box.pack_start(_r_fol, False, False, 0)
        _r_mine.show()
        _r_fol.show()
        vb.pack_start(scope_box, False, False, 0)
        entry = Gtk.SearchEntry()
        entry.set_placeholder_text(hints[kind])
        vb.pack_start(entry, False, False, 0)
        sc = Gtk.ScrolledWindow()
        sc.set_vexpand(True)
        lb = Gtk.ListBox()
        sc.add(lb)
        stack = Gtk.Stack()
        stack.set_vexpand(True)
        stack.add_named(sc, "list")
        class Ghost(Gtk.DrawingArea):
            WIDTHS = (0.82, 0.64, 0.74, 0.50, 0.70, 0.88, 0.58, 0.67, 0.78, 0.46, 0.72, 0.60)

            def __init__(self, ref):
                super().__init__()
                self.ref = ref
                self.t = 0.0
                self.tid = None
                self.set_hexpand(True)
                self.set_vexpand(True)
                self.connect("draw", self._draw)
                self.connect("destroy", lambda *_: self.stop())

            def start(self):
                if self.tid is None:
                    self.tid = GLib.timeout_add(33, self._step)

            def stop(self):
                if self.tid is not None:
                    GLib.source_remove(self.tid)
                    self.tid = None

            def _step(self):
                self.t = (self.t + 0.022) % 1.0
                self.queue_draw()
                return True

            def _draw(self, wd, cr):
                import cairo
                W = wd.get_allocated_width()
                H = wd.get_allocated_height()
                c = self.ref.get_style_context().get_color(Gtk.StateFlags.NORMAL)
                pitch, bh, x0 = 34, 16, 6
                sx = (self.t * 1.7 - 0.35) * W
                g = cairo.LinearGradient(sx - 90, 0, sx + 90, 0)
                g.add_color_stop_rgba(0.0, c.red, c.green, c.blue, 0.10)
                g.add_color_stop_rgba(0.5, c.red, c.green, c.blue, 0.26)
                g.add_color_stop_rgba(1.0, c.red, c.green, c.blue, 0.10)
                cr.set_source(g)
                n = int(H // pitch) + 1
                y = 6
                for i in range(n):
                    bw = (W - 2 * x0) * self.WIDTHS[i % len(self.WIDTHS)]
                    r = bh / 2.0
                    cr.new_sub_path()
                    cr.arc(x0 + r, y + r, r, 1.5708, 4.7124)
                    cr.arc(x0 + bw - r, y + r, r, 4.7124, 1.5708)
                    cr.close_path()
                    y += pitch
                cr.fill()
                return False

        ghost = Ghost(radios[0][0])
        stack.add_named(ghost, "load")
        stack.set_transition_type(Gtk.StackTransitionType.CROSSFADE)
        stack.set_transition_duration(180)
        vb.pack_start(stack, True, True, 0)
        from .tracklist import TrackList
        tl = TrackList(self, stack, entry, scope_box, lambda: kind == "playlists")

        def busy(on):
            if on:
                ghost.start()
                stack.set_visible_child_name("load")
            elif stack.get_visible_child_name() != "detail":
                stack.set_visible_child_name("list")
                GLib.timeout_add(250, lambda: (ghost.stop() if stack.get_visible_child_name() == "list" else None) and False)

        def add_rows(items):
            for it in items:
                name, uri = it[0], it[1]
                row = Gtk.ListBoxRow()
                row.nm, row.uri = name, uri
                row.mine = it[2] if len(it) > 2 else True
                lbl = Gtk.Label(label=name, xalign=0)
                lbl.set_ellipsize(3)
                row.add(lbl)
                lb.add(row)
            lb.show_all()

        def fill(items, k):
            if self._src is not w or k != kind:
                return False
            busy(False)
            for c in lb.get_children():
                lb.remove(c)
            add_rows(items)
            return False

        gen = {"n": 0}

        def append(items, k, token):
            if self._src is not w or k != kind or token != gen["n"]:
                return False
            add_rows(items)
            if any(match(r) for r in lb.get_children()):
                busy(False)
            return False

        def done(items, k, token, st):
            if self._src is not w or k != kind or token != gen["n"]:
                return False
            if st["n"] == 0:
                fill(items, k)
            else:
                busy(False)
            return False

        def refresh(items, k, token):
            if self._src is not w or k != kind or token != gen["n"]:
                return False
            adj = sc.get_vadjustment()
            pos = adj.get_value()
            fill(items, k)
            GLib.idle_add(lambda: adj.set_value(pos) and False)
            return False

        def load(k):
            gen["n"] += 1
            token = gen["n"]
            if k in cache:
                fill(cache[k], k)
                return
            old = self._pl_read() if k == "playlists" else []
            if old:
                fill(old, k)
            else:
                busy(True)
            st = {"n": 0}

            def emit(chunk):
                st["n"] += 1
                GLib.idle_add(append, chunk, k, token)

            def work():
                try:
                    items = self._src_fetch(k, None if old else emit)
                    if items or not old:
                        cache[k] = items
                    if k == "playlists" and items:
                        self._pl_write(items)
                except Exception:
                    items = []
                if not old:
                    GLib.idle_add(done, items, k, token, st)
                elif items and items != old:
                    GLib.idle_add(refresh, items, k, token)
            threading.Thread(target=work, daemon=True).start()

        def switch(button, k):
            nonlocal kind
            if not button.get_active() or k == kind:
                return
            kind = k
            tl.close()
            scope_box.set_visible(k == "playlists")
            flt["q"] = ""
            entry.set_text("")
            entry.set_placeholder_text(hints[k])
            fill([], k)
            load(k)

        for r, k in radios:
            r.connect("toggled", switch, k)

        def match(r):
            if kind != "playlists":
                return True
            if flt["q"]:
                return flt["q"] in r.nm.lower()
            return r.mine == (scope["v"] == "mine")

        lb.set_filter_func(match)

        def on_scope(b, v):
            if b.get_active():
                scope["v"] = v
                lb.invalidate_filter()
        _r_mine.connect("toggled", on_scope, "mine")
        _r_fol.connect("toggled", on_scope, "fol")

        def on_changed(e):
            flt["q"] = e.get_text().lower()
            if kind == "playlists":
                lb.invalidate_filter()
            elif not flt["q"] and kind in cache:
                fill(cache[kind], kind)
        entry.connect("search-changed", on_changed)

        def go(uri):
            self._play_ctx(uri, kind == "tracks")
            self._close_src()

        def pick(name, uri):
            if kind in ("playlists", "albums"):
                tl.open(name, uri)
            else:
                go(uri)

        def on_enter(_e):
            q = entry.get_text().strip()
            if kind == "playlists":
                for r in lb.get_children():
                    if match(r):
                        pick(r.nm, r.uri)
                        break
            elif q:
                gen["n"] += 1
                busy(True)
                def sw(k):
                    try:
                        res = self._src_search(k, q)
                    except Exception:
                        res = []
                    GLib.idle_add(fill, res, k)
                threading.Thread(target=sw, args=(kind,), daemon=True).start()
        entry.connect("activate", on_enter)
        lb.connect("row-activated", lambda _l, r: pick(r.nm, r.uri))
        w.connect("key-press-event",
                  lambda _w, ev: (self._close_src() if ev.keyval == Gdk.KEY_Escape else None) and False)
        w.show_all()
        scope_box.set_visible(kind == "playlists")
        w.present()
        entry.grab_focus()
        load(kind)
