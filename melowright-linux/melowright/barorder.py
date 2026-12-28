import os

PATH = os.path.expanduser("~/.config/melowright/group_order")


def get():
    try:
        with open(PATH) as f:
            v = f.read().strip()
    except OSError:
        return "tlc"
    return v if sorted(v) == sorted("tlc") else "tlc"


def apply(bar, box):
    if not hasattr(bar, "_base"):
        bar._box, bar._base = box, box.get_children()
    lyrics = [bar._spacer, bar.lyr_inline]
    ctrl = [bar.shuffle_btn, bar.prev_btn, bar.play_btn, bar.next_btn, bar.loop_btn]
    groups = {"l": lyrics, "c": ctrl,
              "t": [w for w in bar._base if w not in lyrics + ctrl]}
    grp, seq = getattr(bar, "_grp", None), []
    for w in (w for k in get() for w in groups[k]):
        if grp is not None and w.get_parent() is grp:
            w = grp
        if (w.get_parent() is bar._box and w not in seq
                and w is not bar._box.get_center_widget()):
            seq.append(w)
    for i, w in enumerate(seq):
        bar._box.reorder_child(w, i)


def set_order(bar, v):
    os.makedirs(os.path.dirname(PATH), exist_ok=True)
    with open(PATH, "w") as f:
        f.write(v)
    apply(bar, bar._box)
