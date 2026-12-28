"""Acilista baslatma: ~/.config/autostart dosyasini olusturur / siler."""
import os

from .paths import _base

FILE = os.path.join(_base, "autostart", "spotify-bar.desktop")
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ENTRY = """[Desktop Entry]
Type=Application
Name=melowright
Exec=sh -c 'cd "%s" && exec python3 -m melowright'
X-GNOME-Autostart-enabled=true
"""


def enabled():
    try:
        with open(FILE, encoding="utf-8") as f:
            text = f.read()
    except OSError:
        return False
    return "Hidden=true" not in text and "Autostart-enabled=false" not in text


def set_enabled(on):
    try:
        if on:
            os.makedirs(os.path.dirname(FILE), exist_ok=True)
            with open(FILE, "w", encoding="utf-8") as f:
                f.write(ENTRY % ROOT)
        elif os.path.exists(FILE):
            os.remove(FILE)
    except OSError as err:
        print("autostart:", err)
