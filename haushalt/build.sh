#!/bin/sh
# Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later
#
# Baut die installierbare ZIP-Datei und ein ZIP mit dem Quellcode.
# Aufruf: ./build.sh <Jameica-Verzeichnis> <Hibiscus-Plugin-Verzeichnis>
# Benoetigt ein JDK ab Version 17.
set -e
JAMEICA=${1:?Bitte Jameica-Verzeichnis angeben}
HIBISCUS=${2:?Bitte Hibiscus-Plugin-Verzeichnis angeben}
VERSION=$(sed -n 's/.*name="hibiscus.haushalt" version="\([^"]*\)".*/\1/p' plugin.xml)
STAMP=${STAMP:-$(TZ=Europe/Berlin date +%Y-%m-%d_%H.%M)}
NAME="${STAMP}_hibiscus.haushalt-$VERSION"

CP=$(find "$JAMEICA" "$HIBISCUS" -name '*.jar' | grep -v 'hibiscus.haushalt' | tr '\n' ':')
rm -rf bin dist && mkdir -p bin/test dist/hibiscus.haushalt
javac --release 17 -nowarn -Xlint:none -encoding UTF-8 -d bin/klassen -cp "$CP" $(find src -name '*.java')
javac --release 17 -nowarn -encoding UTF-8 -d bin/test -cp "bin/klassen:$CP" test/*.java
java -cp "bin/test:bin/klassen:$CP" RechnungTest
java -cp "bin/test:bin/klassen:$CP" PostenTest
java -cp "bin/test:bin/klassen:$CP" WisoTest
java -cp "bin/test:bin/klassen:$CP" PaypalTest
java -cp "bin/test:bin/klassen:$CP" KartenTest
java -cp "bin/test:bin/klassen:$CP" VerbundTest
java -cp "bin/test:bin/klassen:$CP" AbrechnungTest
cp LICENSE bin/klassen/
cp plugin.xml LICENSE README.md TODO.md dist/hibiscus.haushalt/
# Bild fuer die Plugin-Liste von Jameica, auf Wunsch: LOGO=bild.png ./build.sh ... (braucht ImageMagick)
if [ -n "$LOGO" ]; then
  for z in "64 img" "96 img/150" "128 img/200" "192 img/300"; do
    set -- $z
    mkdir -p "bin/klassen/$2"
    convert "$LOGO" -trim +repage -resize "$1x$1" -background none -gravity center -extent "$1x$1" -strip "PNG32:bin/klassen/$2/haushalt-logo.png"
  done
  sed -i 's|^  <license>.*|&\n  <icon>haushalt-logo.png</icon>|' dist/hibiscus.haushalt/plugin.xml
fi
jar cf dist/hibiscus.haushalt/hibiscus.haushalt.jar -C bin/klassen .
(cd dist && jar cfM "$NAME.zip" hibiscus.haushalt)

SRC="dist/hibiscus.haushalt-$VERSION-src"
mkdir -p "$SRC"
cp -r src test plugin.xml build.sh README.md TODO.md LICENSE "$SRC/"
(cd dist && jar cfM "$NAME-src.zip" "hibiscus.haushalt-$VERSION-src")
rm -rf "$SRC" bin
