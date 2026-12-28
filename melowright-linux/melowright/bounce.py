"""Dugmeye basinca ikonun ziplamasi."""
from gi.repository import GLib

FRAMES = ((0.0, 0.0), (0.35, -3.0), (0.7, 1.0), (1.0, 0.0))
DURATION = 300000  # mikrosaniye


def _offset(p):
    for (a, ya), (b, yb) in zip(FRAMES, FRAMES[1:]):
        if p <= b:
            return ya + (yb - ya) * (p - a) / (b - a)
    return 0.0


def _draw(btn, cr):
    if btn._bounce_t is not None:
        p = (GLib.get_monotonic_time() - btn._bounce_t) / DURATION
        cr.translate(0, _offset(min(p, 1.0)))
    return False


def _step(btn):
    btn.queue_draw()
    if GLib.get_monotonic_time() - btn._bounce_t < DURATION:
        return True
    btn._bounce_t = None
    return False


def _start(btn):
    running = btn._bounce_t is not None
    btn._bounce_t = GLib.get_monotonic_time()
    if not running:
        GLib.timeout_add(16, _step, btn)


def setup(buttons):
    for b in buttons:
        b._bounce_t = None
        b.get_style_context().add_class("bounce")
        b.connect("draw", _draw)
        b.connect("clicked", _start)
