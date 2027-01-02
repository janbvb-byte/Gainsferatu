#!/usr/bin/env bash
# Legt die fertigen APKs als Update in den Checkout des öffentlichen Repos (janbvb-byte/Gainsferatur-App).
#   ./gradlew assembleRelease && ./veroeffentlichen.sh ../gainsferatur-app "Neuerung 1" "Neuerung 2"
# Danach dort committen und pushen. Jede App ab 1.7.0 findet die neue Version dann von selbst.
set -euo pipefail
cd "$(dirname "$0")"
ziel="${1:?Ordner des öffentlichen Repos fehlt}"
shift
[ $# -gt 0 ] || { echo "Mindestens eine Neuerung angeben" >&2; exit 1; }
sdk="${ANDROID_HOME:-$(sed -n 's/^sdk.dir=//p' local.properties)}"
tools="$(ls -d "$sdk"/build-tools/* | sort -V | tail -n 1)"
# Fingerabdruck des festen Schlüssels, derselbe wie in release.yml.
cert=05b911c5c3a22b54989682bb9b8508ed79a8a168e1c935edc23bbc3904596d65
handy=app/build/outputs/apk/release/app-release.apk
uhr=wear/build/outputs/apk/release/wear-release.apk
for apk in "$handy" "$uhr"; do
  "$tools/apksigner" verify --print-certs "$apk" 2>/dev/null | grep -F "$cert" >/dev/null || { echo "$apk hat die falsche Signatur" >&2; exit 1; }
done
angaben="$("$tools/aapt2" dump badging "$handy" 2>/dev/null)"
code="$(sed -n "1s/.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$angaben")"
name="$(sed -n "1s/.*versionName='\([^']*\)'.*/\1/p" <<<"$angaben")"
mkdir -p "$ziel/apk"
rm -f "$ziel"/apk/gainsferatu-*.apk
cp "$handy" "$ziel/apk/gainsferatu-$name.apk"
cp "$uhr" "$ziel/apk/gainsferatu-uhr-$name.apk"
python3 -I - "$ziel" "$code" "$name" "$@" <<'PY'
import hashlib, json, pathlib, sys
ziel, code, name, *notes = sys.argv[1:]
apk = f"apk/gainsferatu-{name}.apk"
data = pathlib.Path(ziel, apk).read_bytes()
out = dict(versionCode=int(code), versionName=name, apk=apk, size=len(data), sha256=hashlib.sha256(data).hexdigest(), notes=notes)
pathlib.Path(ziel, "version.json").write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY
cat "$ziel/version.json"
