#!/bin/bash
# Kullanim: packaging/build-deb.sh [surum]   (son commit paketlenir)
set -euo pipefail
umask 022
VER="${1:-0.1.0}"
cd "$(dirname "$0")/.."
mkdir -p /tmp/melowright
ROOT="$(mktemp -d /tmp/melowright/deb.XXXXXX)"
chmod 755 "$ROOT"
mkdir -p "$ROOT/DEBIAN" "$ROOT/usr/bin" "$ROOT/usr/share/melowright" "$ROOT/usr/share/applications"

git archive HEAD melowright | tar -x -C "$ROOT/usr/share/melowright"

cat > "$ROOT/usr/bin/melowright" <<'EOF'
#!/bin/sh
cd /usr/share/melowright && exec python3 -m melowright "$@"
EOF
chmod 755 "$ROOT/usr/bin/melowright"

cat > "$ROOT/usr/share/applications/melowright.desktop" <<'EOF'
[Desktop Entry]
Type=Application
Name=melowright
Comment=Spotify control bar and lyrics
Comment[tr]=Spotify kontrol barı ve şarkı sözü
Exec=melowright
Icon=multimedia-audio-player
Terminal=false
Categories=AudioVideo;Audio;
EOF

cat > "$ROOT/DEBIAN/control" <<EOF
Package: melowright
Version: $VER
Section: sound
Priority: optional
Architecture: all
Depends: python3, python3-gi, python3-gi-cairo, python3-cairo, gir1.2-glib-2.0, gir1.2-gtk-3.0, gir1.2-pango-1.0, x11-utils
Maintainer: $(git config user.name || echo unknown) <$(git config user.email || echo unknown@localhost)>
Description: Spotify control bar and lyrics window for Linux (X11)
 GTK control bar for Spotify with synced lyrics. Turkish and English.
EOF

OUT="/tmp/melowright/melowright_${VER}_all.deb"
dpkg-deb --build --root-owner-group "$ROOT" "$OUT"
rm -rf "$ROOT"
echo "HAZIR: $OUT"
