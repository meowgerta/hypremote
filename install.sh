#!/usr/bin/env bash
# Install or upgrade for the current desktop user. No root privileges required.
set -euo pipefail
cd "$(dirname "$0")"
data="${XDG_DATA_HOME:-$HOME/.local/share}"
bin="$HOME/.local/bin"
apps="$data/applications"
icons="$data/icons/hicolor/scalable/apps"
[[ -f hypremote && -s desktop/icons/hypremote.svg && -s packaging/hypremote.desktop ]] ||
  { echo 'Сначала соберите hypremote или распакуйте архив целиком.' >&2; exit 1; }
mkdir -p "$bin" "$apps" "$icons"
tmp=$(mktemp "$bin/.hypremote.XXXXXX")
entry=$(mktemp -d)
trap 'rm -f "$tmp" "$entry/hypremote.desktop"; rmdir "$entry"' EXIT
# Desktop entries are not shell commands. Quote the binary path including spaces.
python3 - "$bin/hypremote" > "$entry/hypremote.desktop" <<'PY'
from pathlib import Path
import sys
exe=sys.argv[1]
if not exe.startswith('/') or any(c in exe for c in '\n\r'):
    raise ValueError('HOME must be an absolute path')
for c in ['\\','"', '$',chr(96)]:
    exe=exe.replace(c, '\\'+c)
exe=exe.replace('\\','\\\\').replace('%','%%')
if not all(c.isalnum() or c in '/._-' for c in exe):
    exe='"'+exe+'"'
print(Path('packaging/hypremote.desktop').read_text().replace('Exec=hypremote','Exec='+exe),end='')
PY
if command -v desktop-file-validate >/dev/null; then desktop-file-validate "$entry/hypremote.desktop"; fi
install -m755 hypremote "$tmp"
mv -f "$tmp" "$bin/hypremote"
install -m644 desktop/icons/hypremote.svg "$icons/hypremote.svg"
install -m644 "$entry/hypremote.desktop" "$apps/hypremote.desktop"
touch "$data/icons/hicolor"
if command -v gtk-update-icon-cache >/dev/null; then gtk-update-icon-cache -q -f -t "$data/icons/hicolor" || true; fi
if command -v update-desktop-database >/dev/null; then update-desktop-database "$apps" || true; fi
echo "Установлен $bin/hypremote"
