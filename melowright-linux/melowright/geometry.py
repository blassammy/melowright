"""Pencere konumu, genislik ve suruklemeyle boyutlandirma."""
import json
import os
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import GLib, Gdk, Gtk
from . import skins, rows
from .common import SLIM_H, COMPACT_H, ONELINE_CHARS, BAR_HEIGHT, EDGE, MARGIN_BOTTOM, MARGIN_RIGHT, MAX_CHARS, MINI_W
from .paths import CONFIG_FILE


class GeometryMixin:
    @property
    def bar_h(self):
        slim = self._slim()
        from . import barsize
        if barsize.custom(self):
            child = self.get_child()
            return max(24, child.get_preferred_height()[0] if child else 0)
        if rows.active(self):
            child = self.get_child()
            need = child.get_preferred_height()[0] if child else 0
            return max(SLIM_H if slim else BAR_HEIGHT, need)
        if getattr(self, "_mini", False) or not (slim or skins.get_flag("oneline", False)):
            return BAR_HEIGHT
        low = SLIM_H if slim else COMPACT_H
        child = self.get_child()
        return max(low, child.get_preferred_height()[0]) if child else low

    def _slim(self):
        return bool(skins.get_flag("slim", False)) and not getattr(self, "_mini", False)

    def _apply_oneline(self):
        slim = self._slim()
        on = (slim or bool(skins.get_flag("oneline", False))) and not self._mini
        self.title.partner = self.artist if on else None
        self.artist.owner = self.title if on else None
        self.title.max_chars = ONELINE_CHARS if on else MAX_CHARS
        self.artist.set_no_show_all(on)
        self.artist.set_visible(not on)
        self._tools.set_orientation(Gtk.Orientation.HORIZONTAL if on
                                    else Gtk.Orientation.VERTICAL)
        self._box.set_margin_top(2 if slim else 1 if on else 4)
        self._box.set_margin_bottom(4 if self._mini or slim else 13 if on else 12)
        from . import slim as slim_mod
        slim_mod.apply(self, slim)
        rows.apply(self)
        slim_mod.dev(self)
        self.title.refresh()
        from . import barsize
        barsize.apply(self)
        self.set_size_request(120, self.bar_h)

    def set_mode(self, **flags):
        if all(v == bool(skins.get_flag(k, False)) for k, v in flags.items()):
            return
        x, y, w = self._geom()
        old = self.bar_h
        for k, v in flags.items():
            skins.set_flag(k, v)
        self._apply_oneline()
        mon = Gdk.Display.get_default().get_monitor_at_point(x + w // 2, y).get_geometry()
        if y + old // 2 > mon.y + mon.height // 2:
            y += old - self.bar_h  # alttaysa alt kenar yerinde kalsin
        self.saved_pos = (x, y)
        self.saved_right = x + w
        self._write_config()
        GLib.idle_add(self._refit)

    def _toggle_mini(self):
        x, y, old = self._geom()
        scr_w = self.get_screen().get_width()
        right = x + old / 2 > scr_w / 2  # sagdaysa sag kenar sabit kalsin
        if not self._mini:
            self._full_w = old
        self._mini = not self._mini
        skins.set_flag("mini", self._mini)
        skins.set_flag("full_w", self._full_w)
        self._cmp_cx = None
        self._apply_mini()
        if self._mini:
            new = MINI_W
        else:
            if self._width_mode() == "fixed":
                new = self.user_w or self._full_w or self.get_child().get_preferred_size()[1].width
            else:
                new = self.get_child().get_preferred_size()[1].width
        if self._anchor() == "center":
            x += (old - new) // 2
        elif right:
            x += old - new
        self._dragged = False
        self.saved_pos = (x, y)
        self.saved_right = x + max(new, MINI_W)
        self._write_config()
        self._place()
        GLib.timeout_add(80, self._place_once)

    def _write_config(self):
        if not self.saved_pos:
            return
        data = {"x": self.saved_pos[0], "y": self.saved_pos[1]}
        if self.saved_right is not None:
            data["r"] = self.saved_right
        if self.user_w:
            data["w"] = self.user_w
        try:
            os.makedirs(os.path.dirname(CONFIG_FILE), exist_ok=True)
            with open(CONFIG_FILE, "w") as f:
                json.dump(data, f)
        except OSError:
            pass

    def _load_pos(self):
        try:
            with open(CONFIG_FILE) as f:
                d = json.load(f)
            return int(d["x"]), int(d["y"])
        except Exception:
            return None

    def _load_right(self):
        try:
            with open(CONFIG_FILE) as f:
                return int(json.load(f)["r"])
        except Exception:
            return None

    def _anchor(self):
        a = skins.get_flag("anchor")
        return a if a in ("right", "center") else "left"

    def set_anchor(self, side):
        if side not in ("left", "center", "right") or side == self._anchor():
            return
        skins.set_flag("anchor", side)
        # barin su anki yeri korunur; bundan sonra secilen kenar sabit kalir
        x, y, w = self._geom()
        self.saved_pos = (x, y)
        self.saved_right = x + w
        self._write_config()
        self._place()

    def _on_press(self, widget, event):
        from . import progfill
        if progfill.press(self, event):
            return True
        if event.button == 3:
            self._popup_menu(event)
            return True
        if event.button == 1:
            if event.type == Gdk.EventType._2BUTTON_PRESS:
                self._press = None
                self._toggle_mini()
                return True
            if event.type != Gdk.EventType.BUTTON_PRESS:
                return True
            edge = None if self._mini else self._edge_at(event.x)
            if edge is not None:
                self._dragged = True
                self._user_sized = True
                self._press = None
                x, y, w = self._geom()
                if self._virtual():
                    # duyarli moddayken kenardan cekmek sabit genislige gecirir
                    skins.set_flag("width_mode", "fixed")
                    self.user_w = w
                    self._set_pad(0, 0)
                    self.resize(w, self.bar_h)
                    self.move(x, y)
                self._rs = (edge, event.x_root, (x, y), w)
            else:
                # tasima, fare biraz oynayinca baslar (cift tiklama bozulmasin)
                self._press = (event.x_root, event.y_root)
                self._mdrag = False
                self._pos0 = tuple(self.get_position())
        return False

    def _edge_at(self, x):
        if self._cmp:
            return None
        w = self._geom()[2]
        x -= self._pl
        if x < EDGE:
            return Gdk.WindowEdge.WEST
        if x > w - EDGE:
            return Gdk.WindowEdge.EAST
        return None

    def _on_motion(self, widget, event):
        from . import progfill
        if progfill.motion(self, event):
            return True
        rs = getattr(self, "_rs", None)
        if rs:
            if not event.state & Gdk.ModifierType.BUTTON1_MASK:
                self._rs = None
            else:
                edge, x0, pos, w0 = rs
                dx = int(event.x_root - x0)
                if edge == Gdk.WindowEdge.EAST:
                    self.resize(max(w0 + dx, 300), self.bar_h)
                else:
                    nw = max(w0 - dx, 300)
                    self.resize(nw, self.bar_h)
                    self.move(pos[0] + w0 - nw, pos[1])
                return True
        if self._mdrag:
            if self._press is None or not event.state & Gdk.ModifierType.BUTTON1_MASK:
                self._mdrag = False
                self._press = None
            else:
                self.move(int(self._pos0[0] + event.x_root - self._press[0]),
                          int(self._pos0[1] + event.y_root - self._press[1]))
                return True
        if self._press:
            if not event.state & Gdk.ModifierType.BUTTON1_MASK:
                self._press = None
            elif abs(event.x_root - self._press[0]) + abs(event.y_root - self._press[1]) > 4:
                self._mdrag = True
                self._dragged = True
                return True
        gw = self.get_window()
        if gw:
            if not self._mini and self._edge_at(event.x) is not None:
                gw.set_cursor(Gdk.Cursor.new_from_name(gw.get_display(), "ew-resize"))
            else:
                gw.set_cursor(None)
        return False

    def _load_w(self):
        try:
            with open(CONFIG_FILE) as f:
                return int(json.load(f)["w"])
        except Exception:
            return None

    def _on_configure(self, widget, event):
        if self._dragged:
            if self._save_timer:
                GLib.source_remove(self._save_timer)
            self._save_timer = GLib.timeout_add(400, self._save_pos)
        return False

    def _save_pos(self):
        gw = self.get_window()
        if gw:
            ptr = Gdk.Display.get_default().get_default_seat().get_pointer()
            if gw.get_device_position(ptr)[3] & Gdk.ModifierType.BUTTON1_MASK:
                self._save_timer = GLib.timeout_add(200, self._save_pos)
                return False
        self._save_timer = None
        self._dragged = False
        x, y, w = self._geom()
        if self._cmp and self._cmp_fw and not self._mini:
            cx = x + w / 2.0
            self._cmp_cx = cx
            w = int(self._cmp_fw)
            x = int(cx - w / 2.0)
        self.saved_pos = (x, y)
        self.saved_right = x + w
        data = {"x": x, "y": y, "r": self.saved_right}
        if self._mini:
            if self.user_w:
                data["w"] = self.user_w
        elif (self._user_sized or self.user_w) and self._width_mode() == "fixed" and not self._cmp:
            self.user_w = w
            data["w"] = self.user_w
        elif self.user_w:
            data["w"] = self.user_w
        try:
            os.makedirs(os.path.dirname(CONFIG_FILE), exist_ok=True)
            with open(CONFIG_FILE, "w") as f:
                json.dump(data, f)
        except OSError:
            pass
        if self._virtual():
            self._place()
        c = getattr(self, "_ctrl", None)
        if c and not c.docked():
            c.snap()
        return False

    def _width_mode(self):
        m = skins.get_flag("width_mode")
        if m in ("responsive", "fixed"):
            return m
        return "fixed" if self.user_w else "responsive"

    def set_width_mode(self, mode):
        if mode not in ("responsive", "fixed") or mode == self._width_mode():
            return
        skins.set_flag("width_mode", mode)
        if mode == "fixed" and not self.user_w and not self._mini:
            self.user_w = self._geom()[2]
        try:
            self._write_config()
        except Exception:
            pass
        GLib.idle_add(self._refit)

    _pl = 0  # gorunen barin solundaki / sagindaki seffaf bosluk
    _pr = 0
    _cmp = False
    _cmp_nl = False
    _cmp_cx = None
    _cmp_fw = None
    _rp_n = 0
    _mdrag = False
    _pos0 = (0, 0)

    def cmp_set_nl(self, on):
        self._cmp_nl = bool(on)
        self.cmp_apply()

    def cmp_apply(self):
        if not self._cmp_nl and not self._cmp:
            return
        on = self._cmp_nl and bool(skins.get_flag("lyr_compact", False))
        if on == self._cmp:
            return
        self._cmp = on
        try:
            self.lyr_inline.refresh(False)
        except Exception:
            pass
        GLib.idle_add(self._refit)

    def _virtual(self):
        return not self._mini and self._width_mode() == "responsive"

    def _geom(self):
        """Gorunen barin (x, pencere y, genislik) degerleri."""
        x, y = self.get_position()
        return x + self._pl, y, self.get_size()[0] - self._pl - self._pr

    def _set_pad(self, left, right):
        if (left, right) != (self._pl, self._pr):
            self._pl, self._pr = left, right
            self.get_child().set_margin_start(left)
            self.get_child().set_margin_end(right)
            self._shape()

    def _content_width(self):
        ov = self.get_child()
        nat = ov.get_preferred_size()[1].width
        c = getattr(self, "_ctrl", None)
        need = c.body.get_preferred_width()[1] if c and c.docked() else 0
        return max(nat - ov.get_margin_start() - ov.get_margin_end(), need, 120)

    def _max_width(self, content):
        """En uzun yaziyla barin alabilecegi genislik."""
        cap = self.title._layout("x" * self.title.max_chars).get_pixel_size()[0] + 1
        cur = max(self.title.get_preferred_width()[1], self.artist.get_preferred_width()[1])
        return content + max(cap - cur, 0)

    def _refit(self):
        self._place()
        return False

    def _place_once(self):
        self._place()
        return False

    def _place(self):
        h = self.bar_h
        virtual = self._virtual() and not self._cmp
        content = self._content_width()
        if self._mini:
            width = MINI_W
        elif self._cmp:
            width = content
        elif virtual:
            width = content
        else:
            width = self.user_w or content
        right = self._anchor() == "right"
        center = self._anchor() == "center"
        display = Gdk.Display.get_default()
        monitor = display.get_primary_monitor() or display.get_monitor(0)
        if self.saved_pos:
            x, y = self.saved_pos
            if right and self.saved_right is not None:
                x = self.saved_right - width
            elif center and self.saved_right is not None:
                x = (x + self.saved_right - width) // 2
            monitor = display.get_monitor_at_point(x + width // 2, y)
            geo = monitor.get_geometry()
        else:
            geo = monitor.get_geometry()
            x = geo.x + geo.width - width - MARGIN_RIGHT
            y = geo.y + geo.height - h - MARGIN_BOTTOM
        if not self._mini:
            if not self._cmp:
                self._cmp_fw = width
                self._cmp_cx = x + width / 2.0
            elif self._cmp_cx is not None:
                x = int(self._cmp_cx - width / 2.0)
                x = max(geo.x, min(x, geo.x + geo.width - width))
        left_pad = right_pad = 0
        if virtual:
            # pencere en genis haline gore sabit; ekran disina tasmaz
            space = x + width - geo.x if right else geo.x + geo.width - x
            if center:  # iki yana esit buyur
                space = width + 2 * min(x - geo.x, geo.x + geo.width - x - width)
            total = max(width, min(self._max_width(width), space))
            if center:
                left_pad = (total - width) // 2
                right_pad = total - width - left_pad
            elif right:
                left_pad = total - width
            else:
                right_pad = total - width
            width, x = total, x - left_pad
        self._set_pad(left_pad, right_pad)
        c = getattr(self, "_ctrl", None)
        if c:
            GLib.timeout_add(60, c.follow)
        if tuple(self.get_size()) != (width, h):
            self.unmaximize()
            self.resize(width, h)
            if self._rp_n < 4:
                self._rp_n += 1
                GLib.timeout_add(300, self._place_once)
        else:
            self._rp_n = 0
        if tuple(self.get_position()) != (x, y):
            self.move(x, y)
