"""Calma kontrolu: MPRIS, Web API, ses ve cihaz degistirme."""
import threading
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import GLib, Gio
from .common import BUS_NAME, OBJ_PATH, PLAYER_IFACE, _load_last, _save_last
from .i18n import tr


class PlayerMixin:
    _web = False
    _lastid = None
    _wcache = None
    _wt = 0
    _wbusy = False

    def _web_poll(self):
        import time, threading
        if self._wbusy or time.time() - self._wt < 3:
            return
        self._wbusy = True
        def work():
            try:
                from . import auth
                d = auth.api("GET", "/me/player")
                dv = d.get("device") if d else None
                if dv and dv.get("id") and dv["id"] != self._lastid:
                    self._lastid = dv["id"]
                    _save_last({"id": dv["id"], "name": dv.get("name"), "type": dv.get("type")})
                if dv and dv.get("volume_percent") is not None and time.time() - self._voltime > 3:
                    GLib.idle_add(self._set_vol, dv["volume_percent"])
                if dv and dv.get("type"):
                    self._devtype = dv["type"]
                    GLib.idle_add(self._show_device)
                self._wcache = (d, time.time()) if d and d.get("item") else None
            except Exception:
                import traceback; traceback.print_exc()
                self._wcache = None
            self._wt = time.time()
            self._wbusy = False
        threading.Thread(target=work, daemon=True).start()

    def _show_device(self):
        from . import slim
        self.dev_btn.set_kind("pc" if self._devtype == "Computer" else "phone")
        if slim.volume(self):
            self.set_size_request(120, self.bar_h)
            self._refit()
        return False

    def _web_state(self):
        import time
        self._web_poll()
        c = self._wcache
        if not c:
            return None
        d, t = c
        p = getattr(self, "_dbg", None)
        if p is not c:
            if p and p[0]["item"].get("id") == d["item"].get("id") and p[0].get("is_playing") and d.get("is_playing"):
                fark = (p[0].get("progress_ms") or 0) + (t - p[1]) * 1000 - (d.get("progress_ms") or 0)
                print("SYNC fark_ms", int(fark), flush=True)
            self._dbg = c
        it = d["item"]
        playing = bool(d.get("is_playing"))
        pos = d.get("progress_ms") or 0
        if playing:
            pos += (time.time() - t) * 1000
        rep = {"off": "None", "context": "Playlist", "track": "Track"}.get(d.get("repeat_state"), "None")
        return {
            "PlaybackStatus": "Playing" if playing else "Paused",
            "Position": int(pos * 1000),
            "Shuffle": bool(d.get("shuffle_state")),
            "LoopStatus": rep,
            "Metadata": {
                "mpris:trackid": "/com/spotify/track/" + str(it.get("id")),
                "mpris:length": int((it.get("duration_ms") or 0) * 1000),
                "mpris:artUrl": next((i.get("url") for i in
                                      ((it.get("album") or {}).get("images") or [])[-2:]), ""),
                "xesam:title": it.get("name") or tr("unknown"),
                "xesam:artist": [x["name"] for x in it.get("artists", [])],
            }}

    def _get_state(self):
        self._web_poll()
        s = self._m_state()
        if s and s.get("PlaybackStatus") == "Playing":
            self._web = False
            return s
        w = self._web_state()
        if w and w.get("PlaybackStatus") == "Playing":
            self._web = True
            return w
        if s and s.get("PlaybackStatus") in ("Playing", "Paused"):
            self._web = False
            return s
        self._web = w is not None
        return w or s

    def _wapi(self, method, path, params=None):
        import threading
        def work():
            from . import auth
            auth.api(method, path, params, {})
            self._wt = 0
        threading.Thread(target=work, daemon=True).start()
        GLib.timeout_add(600, lambda: self._tick() and False)

    def _call(self, method):
        if method in ("Play", "PlayPause") and not self._web:
            ls = self._m_state()
            if ls and ls.get("PlaybackStatus") in ("Playing", "Paused"):
                return self._m_call(method)
        if not self._web and method not in ("Play", "PlayPause"):
            return self._m_call(method)
        m = {"Next": ("POST", "/me/player/next"), "Previous": ("POST", "/me/player/previous"),
             "Play": ("PUT", "/me/player/play"), "Pause": ("PUT", "/me/player/pause")}
        if method in ("Play", "PlayPause"):
            import threading
            st = (self._wcache or ({},))[0] or {}
            def smart():
                from . import auth
                if st.get("is_playing"):
                    auth.api("PUT", "/me/player/pause", None, {})
                elif st.get("device"):
                    auth.api("PUT", "/me/player/play", None, {})
                else:
                    d = auth.api("GET", "/me/player")
                    if d and d.get("device") and d.get("is_playing"):
                        auth.api("PUT", "/me/player/pause", None, {})
                    else:
                        self._resume()
                        return
                self._wt = 0
                GLib.timeout_add(250, lambda: self._tick() and False)
            threading.Thread(target=smart, daemon=True).start()
            return
        if method in m:
            self._wapi(*m[method])

    def _seek_to(self, pos):
        if not self._web:
            return self._m_seek(pos)
        self._wapi("PUT", "/me/player/seek", {"position_ms": int(pos / 1000)})

    def _set_prop(self, name, value):
        if not self._web:
            return self._m_prop(name, value)
        v = value.unpack()
        if name == "Shuffle":
            self._wapi("PUT", "/me/player/shuffle", {"state": "true" if v else "false"})
        elif name == "LoopStatus":
            self._wapi("PUT", "/me/player/repeat", {"state": {"None": "off", "Playlist": "context", "Track": "track"}[v]})

    def _set_vol(self, v):
        self._volblock = True
        self.vol.set_value(v)
        self._volblock = False
        return False

    def _on_vol(self, sc):
        import time
        if self._volblock:
            return
        self._voltime = time.time()
        if self._volsrc:
            GLib.source_remove(self._volsrc)
        v = int(sc.get_value())
        def send():
            self._volsrc = None
            from . import auth
            threading.Thread(target=lambda: auth.api("PUT", "/me/player/volume", {"volume_percent": v}, {}),
                             daemon=True).start()
            return False
        self._volsrc = GLib.timeout_add(150, send)

    def _switch_dev(self, *_):
        import threading
        threading.Thread(target=self._switch_work, daemon=True).start()

    def _switch_work(self):
        import time, subprocess
        from . import auth
        want = "Smartphone" if self._devtype == "Computer" else "Computer"
        try:
            d = auth.api("GET", "/me/player")
            play = bool(d and d.get("is_playing"))
            found = None
            for i in range(30 if want == "Computer" else 1):
                ds = (auth.api("GET", "/me/player/devices") or {}).get("devices", [])
                t = [x for x in ds if (x.get("type") == "Computer") == (want == "Computer")]
                if t:
                    found = t[0]
                    break
                if want == "Computer" and i == 0 and self._m_state() is None:
                    subprocess.Popen(["flatpak", "run", "com.spotify.Client"],
                                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                                     start_new_session=True)
                time.sleep(1)
            if not found:
                return
            auth.api("PUT", "/me/player", None, {"device_ids": [found["id"]], "play": play})
            _save_last({"id": found["id"], "name": found.get("name"), "type": found.get("type")})
            self._devtype = found.get("type")
            GLib.idle_add(self._show_device)
        except Exception as e:
            print("switch error", e)
        finally:
            self._wt = 0

    def _resume(self):
        import time, subprocess
        from . import auth
        try:
            d = auth.api("GET", "/me/player")
            if d and d.get("device"):
                if not d.get("is_playing"):
                    auth.api("PUT", "/me/player/play", None, {})
                return
            last = _load_last()
            if last and last.get("id"):
                if auth.api("PUT", "/me/player", None, {"device_ids": [last["id"]], "play": True}) is not None:
                    return
            if self._m_state() is None:
                subprocess.Popen(["flatpak", "run", "com.spotify.Client"],
                                 stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                                 start_new_session=True)
            for _ in range(30):
                time.sleep(1)
                ds = (auth.api("GET", "/me/player/devices") or {}).get("devices", [])
                pc = [x for x in ds if x.get("type") == "Computer"]
                if pc:
                    time.sleep(1)
                    auth.api("PUT", "/me/player", None, {"device_ids": [pc[0]["id"]], "play": True})
                    return
        except Exception as e:
            print("resume error", e)
        finally:
            self._wt = 0

    def _proxy(self, iface):
        return Gio.DBusProxy.new_sync(
            self.bus, Gio.DBusProxyFlags.NONE, None,
            BUS_NAME, OBJ_PATH, iface, None)

    def _m_call(self, method):
        try:
            self._proxy(PLAYER_IFACE).call_sync(method, None, Gio.DBusCallFlags.NONE, 500, None)
        except GLib.Error:
            pass
        GLib.timeout_add(150, lambda: self._tick() and False)

    def _m_state(self):
        try:
            props = self._proxy("org.freedesktop.DBus.Properties")
            res = props.call_sync(
                "GetAll", GLib.Variant("(s)", (PLAYER_IFACE,)),
                Gio.DBusCallFlags.NONE, 500, None)
            return res.unpack()[0]
        except GLib.Error:
            return None

    def _m_seek(self, pos):
        try:
            cur = int((self._get_state() or {}).get("Position", 0) or 0)
            self._proxy(PLAYER_IFACE).call_sync(
                "Seek", GLib.Variant("(x)", (int(pos) - cur,)),
                Gio.DBusCallFlags.NONE, 500, None)
        except Exception:
            try:
                self._proxy(PLAYER_IFACE).call_sync(
                    "SetPosition", GLib.Variant("(ox)", (self._track_id, int(pos))),
                    Gio.DBusCallFlags.NONE, 500, None)
            except Exception:
                pass
        GLib.timeout_add(300, lambda: self._tick() and False)

    def _m_prop(self, name, value):
        try:
            self._proxy("org.freedesktop.DBus.Properties").call_sync(
                "Set", GLib.Variant("(ssv)", (PLAYER_IFACE, name, value)),
                Gio.DBusCallFlags.NONE, 500, None)
        except GLib.Error:
            pass
        GLib.timeout_add(150, lambda: self._tick() and False)
