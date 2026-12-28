import threading
import time

from gi.repository import GLib, Gtk

from . import auth, i18n

ACCENT = "#9b6cff"
PAGE = 20
TTL = 600


def _fetch_page(kind, sid, off):
    path = f"/playlists/{sid}/items" if kind == "playlist" else f"/albums/{sid}/tracks"
    print("tracklist: istek", kind, off, flush=True)
    d = auth.api("GET", path, {"limit": PAGE, "offset": off})
    if not isinstance(d, dict) or "items" not in d:
        return None
    rows = []
    for i, it in enumerate(d["items"]):
        t = (it.get("item") or it.get("track")) if kind == "playlist" else it
        if t and t.get("uri"):
            who = ", ".join(a.get("name") or "" for a in t.get("artists") or [])
            rows.append((off + i, t.get("name") or "", who, t["uri"]))
    return rows, bool(d.get("next"))


class TrackList:
    def __init__(self, bar, stack, entry, scope_box, is_playlists):
        self.bar, self.stack, self.entry = bar, stack, entry
        self.scope_box, self.is_playlists = scope_box, is_playlists
        self.token = 0
        self.page = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=6)
        self.page.show()
        stack.add_named(self.page, "detail")

    def _play(self, uri, pos=None):
        self.bar._play_ctx(uri, False, pos)
        self.bar._close_src()

    def close(self):
        self.token += 1
        if self.stack.get_visible_child_name() != "detail":
            return
        self.stack.set_visible_child_name("list")
        self.entry.show()
        self.scope_box.set_visible(self.is_playlists())

    def open(self, name, uri):
        parts = uri.split(":")
        if len(parts) < 3 or parts[-2] not in ("playlist", "album"):
            self._play(uri)
            return
        tr = i18n.get_lang() == "tr"
        self.token += 1
        token = self.token
        for c in self.page.get_children():
            c.destroy()
        head = Gtk.Box(spacing=8)
        back = Gtk.Button(label="\u2190 " + ("Geri" if tr else "Back"))
        back.connect("clicked", lambda *_: self.close())
        title = Gtk.Label(label=name, xalign=0)
        title.set_ellipsize(3)
        head.pack_start(back, False, False, 0)
        head.pack_start(title, True, True, 0)
        start = Gtk.Button(label="\u25b6 " + ("Ba\u015ftan \u00e7al" if tr else "Play from start"))
        start.connect("clicked", lambda *_: self._play(uri, 0))
        sc = Gtk.ScrolledWindow()
        sc.set_vexpand(True)
        lb = Gtk.ListBox()
        lb.connect("row-activated", lambda _l, r: self._play(uri, r.pos))
        sc.add(lb)
        wait = Gtk.Spinner()
        for w, grow in ((head, False), (start, False), (sc, True), (wait, False)):
            self.page.pack_start(w, grow, grow, 0)
        self.page.show_all()
        wait.hide()
        self.entry.hide()
        self.scope_box.hide()
        self.stack.set_visible_child_name("detail")

        cache = self.bar.__dict__.setdefault("_tl_cache", {})
        st = cache.get(uri)
        if not st or time.time() - st["t"] > TTL:
            st = cache[uri] = {"rows": [], "off": 0, "more": True, "t": time.time()}
        run = {"busy": False, "retry": 0.0, "now": None}

        def add(rows):
            for pos, song, who, turi in rows:
                n = len(lb.get_children()) + 1
                lb.add(self._row(n, pos, song, who, turi == run["now"]))
            lb.show_all()

        def done(res, first):
            if res is not None and st["off"] == res[2]:
                st["rows"] += res[0]
                st["off"] += PAGE
                st["more"] = res[1]
            if token != self.token or self.bar._src is None:
                return False
            run["busy"] = False
            wait.stop()
            wait.hide()
            if first:
                if res is None and not st["rows"]:
                    self._play(uri)
                    return False
                add(st["rows"])
            elif res is None:
                run["retry"] = time.time() + 30
            else:
                add(res[0])
            return False

        def load(first=False):
            if run["busy"] or time.time() < run["retry"]:
                return
            if not first and not st["more"]:
                return
            run["busy"] = True
            wait.show()
            wait.start()
            off = st["off"]
            need = not st["rows"] if first else True

            def work():
                res = None
                try:
                    if first:
                        d = auth.api("GET", "/me/player")
                        run["now"] = ((d or {}).get("item") or {}).get("uri")
                    if need:
                        got = _fetch_page(parts[-2], parts[-1], off)
                        if got:
                            res = (got[0], got[1], off)
                except Exception as e:
                    print("tracklist:", e, flush=True)
                GLib.idle_add(done, res, first)

            threading.Thread(target=work, daemon=True).start()

        def scrolled(adj):
            size = adj.get_page_size()
            if lb.get_children() and adj.get_upper() > size and adj.get_value() + size >= adj.get_upper() - 60:
                load()

        sc.get_vadjustment().connect("value-changed", scrolled)
        load(True)

    def _row(self, n, pos, song, who, playing):
        row = Gtk.ListBoxRow()
        row.pos = pos
        box = Gtk.Box(spacing=8)
        bar = Gtk.Box()
        bar.set_size_request(3, -1)
        if playing:
            css = Gtk.CssProvider()
            css.load_from_data(("* { background-color: %s; }" % ACCENT).encode())
            bar.get_style_context().add_provider(css, Gtk.STYLE_PROVIDER_PRIORITY_USER)
        num = Gtk.Label(label=str(n), xalign=1)
        num.set_width_chars(3)
        text = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        top = Gtk.Label(xalign=0)
        esc = GLib.markup_escape_text(song)
        top.set_markup(f'<span foreground="{ACCENT}">{esc}</span>' if playing else esc)
        sub = Gtk.Label(xalign=0)
        sub.set_markup(f'<span size="small" alpha="60%">{GLib.markup_escape_text(who)}</span>')
        for lbl in (top, sub):
            lbl.set_ellipsize(3)
            text.pack_start(lbl, False, False, 0)
        box.pack_start(bar, False, False, 0)
        box.pack_start(num, False, False, 0)
        box.pack_start(text, True, True, 0)
        row.add(box)
        return row
