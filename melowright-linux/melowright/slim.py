"""Ince mod: alcak bar, ince ilerleme cizgisi, ses ikonu ve tek menu dugmesi."""
import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
from gi.repository import Gtk, Gdk
from .i18n import tr

CSS = b"""
window.slim button { min-height: 20px; min-width: 22px; padding: 0; margin: 0; }
window.slim button.mindot { min-width: 14px; }
window.slim button.closedot { min-width: 11px; min-height: 11px; }
scale.slimprog { min-height: 8px; padding: 0; margin: 0; }
scale.slimprog trough, scale.slimprog highlight { min-height: 2px; }
scale.slimprog:hover trough, scale.slimprog:hover highlight { min-height: 5px; }
scale.slimprog slider { min-width: 1px; min-height: 1px; margin: 0; background: transparent; }
"""


def setup(bar, box):
    p = Gtk.CssProvider()
    p.load_from_data(CSS)
    Gtk.StyleContext.add_provider_for_screen(
        Gdk.Screen.get_default(), p, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION + 2)

    vb = Gtk.Button()
    vb.add(Gtk.Image.new_from_icon_name("audio-volume-high-symbolic", Gtk.IconSize.MENU))
    vb.set_relief(Gtk.ReliefStyle.NONE)
    vb.set_can_focus(False)
    vb.set_valign(Gtk.Align.CENTER)
    vb.set_tooltip_text(tr("volume"))
    vb.add_events(Gdk.EventMask.SCROLL_MASK)
    vb.connect("scroll-event", _scroll, bar)
    vb.connect("clicked", _volume_popup, bar)
    box.pack_start(vb, False, False, 0)
    box.reorder_child(vb, box.get_children().index(bar.vol) + 1)

    more = Gtk.Button(label="\u22ee")
    more.get_style_context().add_class("mindot")
    more.set_can_focus(False)
    more.connect("clicked", _menu, bar)
    bar._strip_texts[0].get_parent().pack_start(more, False, False, 0)

    for w in (vb, more):
        w.get_child().show()
        w.set_no_show_all(True)
    bar._vol_btn, bar._more_btn, bar._vol_pop = vb, more, None


def apply(bar, on):
    ctx = bar.get_style_context()
    pctx = bar.progress.get_style_context()
    (ctx.add_class if on else ctx.remove_class)("slim")
    (pctx.add_class if on else pctx.remove_class)("slimprog")
    bar.progress.set_margin_bottom(0 if on else 3)
    bar.progress.set_margin_start(10 if on else 46)
    bar.progress.set_margin_end(10 if on else 46)
    if not on:
        bar.progress.set_tooltip_text(None)
    for w in (bar.time_cur, bar.time_len):
        w.set_no_show_all(on)
        w.set_visible(not on)
    bar._vol_btn.set_visible(on)
    bar._more_btn.set_visible(on)
    if not on and bar._vol_pop:
        bar._vol_pop.destroy()
        bar._vol_pop = None
    if not bar._mini:
        for w in [bar.vol, bar._down_btn] + bar._strip_texts:
            w.set_no_show_all(on)
            w.set_visible(not on)
        bar._queue_align()
    volume(bar)


def dev(bar):
    """Telefon/bilgisayar dugmesi ayardan kapatilabilir."""
    from . import skins
    on = bool(skins.get_flag("show_dev", True)) and not bar._mini
    bar.dev_btn.set_no_show_all(not on)
    bar.dev_btn.set_visible(on)


def volume(bar):
    """Ses dugmesi yalnizca bilgisayarda calarken gorunur. Degistiyse True."""
    if bar._mini:
        return False
    pc, slim, changed = bar._devtype == "Computer", bar._slim(), False
    for w, on in ((bar.vol, pc and not slim), (bar._vol_btn, pc and slim)):
        changed = changed or w.get_visible() != on
        w.set_no_show_all(not on)
        w.set_visible(on)
    if not pc and bar._vol_pop:
        bar._vol_pop.destroy()
        bar._vol_pop = None
    return changed


def _scroll(_w, e, bar):
    step = {Gdk.ScrollDirection.UP: 5, Gdk.ScrollDirection.DOWN: -5}.get(e.direction, 0)
    bar.vol.set_value(bar.vol.get_value() + step)
    return True


def _volume_popup(btn, bar):
    if bar._vol_pop:
        bar._vol_pop.destroy()
        bar._vol_pop = None
        return
    win = Gtk.Window(type=Gtk.WindowType.POPUP)
    sc = Gtk.Scale(orientation=Gtk.Orientation.VERTICAL, adjustment=bar.vol.get_adjustment())
    sc.set_inverted(True)
    sc.set_draw_value(False)
    sc.set_size_request(28, 110)
    win.add(sc)

    def leave(w, e):
        if (e.mode == Gdk.CrossingMode.NORMAL and e.detail != Gdk.NotifyType.INFERIOR
                and not e.state & Gdk.ModifierType.BUTTON1_MASK):
            bar._vol_pop = None
            w.destroy()
        return False

    win.connect("leave-notify-event", leave)
    host = btn.get_toplevel()
    bx, by = btn.translate_coordinates(host, 0, 0)
    x, y = host.get_position()
    top = y + by - 112
    win.move(x + bx, top if top >= 0 else y + host.get_allocated_height())
    bar._vol_pop = win
    win.show_all()


def _menu(btn, bar):
    m = Gtk.Menu()
    for text, cb in ((tr("settings"), bar.open_settings), (tr("lyrics"), bar.open_lyrics),
                     (tr("pick_music"), bar._source_menu), (tr("to_panel"), bar._to_panel),
                     (tr("quit"), Gtk.main_quit)):
        item = Gtk.MenuItem(label=text)
        item.connect("activate", lambda _i, f=cb: f())
        m.append(item)
    m.show_all()
    bar._menu = m
    m.popup_at_widget(btn, Gdk.Gravity.NORTH_EAST, Gdk.Gravity.SOUTH_EAST,
                      Gtk.get_current_event())
