#!/bin/sh
# Hibiscus Einfach - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later
#
# Baut das Plugin "hibiscus.einfach" als installierbare ZIP-Datei
# sowie ein ZIP mit dem Quellcode.
#
# Aufruf:
#   ./build.sh <Jameica-Verzeichnis> <Hibiscus-Plugin-Verzeichnis>
# Beispiel (Linux):
#   ./build.sh /opt/jameica ~/.jameica/plugins/hibiscus
#
# Benoetigt ein JDK ab Version 17.
set -e
JAMEICA=${1:?Bitte Jameica-Verzeichnis angeben}
HIBISCUS=${2:?Bitte Hibiscus-Plugin-Verzeichnis angeben}
VERSION=$(sed -n 's/.*name="hibiscus.einfach" version="\([^"]*\)".*/\1/p' plugin.xml)

# Datum und Uhrzeit (deutsche Zeit) vor jeden Dateinamen, z.B. 2026-11-14_10.19_
# Kann von aussen vorgegeben werden: STAMP=2026-11-14_10.19 ./build.sh ...
STAMP=${STAMP:-$(TZ=Europe/Berlin date +%Y-%m-%d_%H.%M)}
NAME="${STAMP}_hibiscus.einfach-$VERSION"

CP=$(find "$JAMEICA" "$HIBISCUS" -name '*.jar' | grep -v '/swt/.*/.*/' | tr '\n' ':')
rm -rf bin dist && mkdir -p bin dist/hibiscus.einfach
javac --release 17 -nowarn -encoding UTF-8 -d bin -cp "$CP" $(find src -name '*.java')

# Quellcode und Lizenz mit in die .jar (wird von Jameica ignoriert)
cp -r src/. bin/
cp LICENSE NOTICE bin/

(cd bin && jar cf ../dist/hibiscus.einfach/hibiscus.einfach.jar .)
cp plugin.xml LICENSE NOTICE dist/hibiscus.einfach/
(cd dist && jar cfM "$NAME.zip" hibiscus.einfach)

# Quellcode-Paket
SRC="dist/hibiscus.einfach-$VERSION-src"
mkdir -p $SRC
cp -r src docs plugin.xml build.sh README.md CHANGELOG.md LICENSE NOTICE $SRC/
(cd dist && jar cfM "$NAME-src.zip" "hibiscus.einfach-$VERSION-src")
rm -rf $SRC bin

echo "Fertig:"
echo "  dist/$NAME.zip      (zum Installieren)"
echo "  dist/$NAME-src.zip  (Quellcode)"
