"""Font kalinligi: normal / kalin."""
import gi

gi.require_version("Gtk", "3.0")
from gi.repository import Gtk, Pango

from . import skins

_cur = None


def values():
    global _cur
    if _cur is None:
        v = skins.get_flag("font_weight", {})
        _cur = dict(v) if isinstance(v, dict) else {}
    return _cur


def apply_to(fd, key):
    if values().get(key) == "bold":
        fd.set_weight(Pango.Weight.BOLD)
    return fd


def css(key):
    return 700 if values().get(key) == "bold" else None


def label(button, key):
    on = values().get(key) == "bold"
    button.get_child().set_markup(
        '<span face="Sans" size="9500" weight="%s">b</span>' % ("heavy" if on else "light"))
    ctx = button.get_style_context()
    (ctx.add_class if on else ctx.remove_class)("on")


def button(key, changed):
    b = Gtk.Button(label="b", valign=Gtk.Align.CENTER, halign=Gtk.Align.START)
    b.get_style_context().add_class("fw-btn")

    def clicked(*_):
        values()[key] = "" if values().get(key) == "bold" else "bold"
        label(b, key)
        changed()

    b.connect("clicked", clicked)
    label(b, key)
    return b


def save():
    skins.set_flag("font_weight", values())


def revert():
    global _cur
    _cur = None
