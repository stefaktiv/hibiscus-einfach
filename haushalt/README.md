# Hibiscus Haushalt 0.2.0

Plugin für Jameica/Hibiscus. Erster Teil: Zählerstände für Strom, Einspeisung, Wasser, Gas und andere Zähler.
Lizenz: GPL-2.0-or-later, Copyright (c) 2026 stefaktiv.

## Installieren

1. Datenbank sichern. Bei MariaDB geht das mit `mariadb-dump`, nicht mit der Sicherung in Jameica.
2. In Jameica unter „Datei > Einstellungen > Plugins“ das Plugin manuell aus der ZIP-Datei installieren.
3. Jameica neu starten. In der Navigation erscheint „Haushalt“.

Eine ältere Version des Plugins ersetzt du genauso. Deine Daten bleiben erhalten.

Beim ersten Start legt das Plugin drei eigene Tabellen in der Hibiscus-Datenbank an: `haushalt_zaehler`,
`haushalt_stand` und `haushalt_tarif`. Der Datenbank-Benutzer braucht dafür die Rechte CREATE und REFERENCES.
Die Tabellen von Hibiscus werden nur gelesen und nie verändert.

## Benutzen

1. **Zähler anlegen:** „Zähler und Verbrauch > Neuer Zähler“.
2. **Stände eintragen:** „Zählerstände erfassen“ zeigt alle Zähler auf einer Seite.
   Ältere Stände trägst du beim Zähler ein oder liest sie als CSV-Datei ein.
3. **Preise eintragen:** Arbeitspreis, Grundpreis und Abschlag mit dem Datum, ab dem sie gelten.
   Bei Gas kommen Brennwert und Zustandszahl von der Rechnung dazu.
4. **Auswerten:** „Verbrauch und Kosten“ zeigt jedes Abrechnungsjahr mit voraussichtlicher Nachzahlung oder Guthaben.

**Zählertausch:** Zwei Stände mit demselben Datum eintragen, erst den Endstand des alten Zählers, dann den
Anfangsstand des neuen mit dem Häkchen „Neuer Zähler“.

**CSV-Datei:** Zwei Spalten genügen, zum Beispiel `01.02.2025;12345,6`. Mit Kopfzeile erkennt das Plugin die Spalten
„Datum“, „Stand“ oder „Zählerstand“ und „Notiz“. Es liest immer nur in den geöffneten Zähler ein.

## Aus WISO Mein Geld übernehmen

1. In WISO jeden Zähler als Excel-Datei exportieren.
2. „Zähler und Verbrauch > Aus WISO übernehmen“ wählen. Du kannst mehrere Dateien auf einmal markieren.
3. Die Übersicht prüfen und bestätigen. Erst danach wird gespeichert, und zwar alles oder nichts.

- Gibt es einen Zähler mit derselben Bezeichnung schon, kommen nur fehlende Stände und Preise dazu.
- Die Art errät das Plugin aus der Bezeichnung. Unter „Zähler bearbeiten“ lässt sie sich ändern.
- Die Zählernummer steht nicht in der Excel-Datei und muss von Hand eingetragen werden.
- WISO kennzeichnet einen Zählertausch in der Excel-Datei nicht. Das Plugin erkennt ihn daran, dass Stand und Verbrauch
  nicht zusammenpassen, und ergänzt den fehlenden Stand so, dass der Verbrauch aus WISO erhalten bleibt. Ergänzte Stände
  haben eine Notiz. Steht in WISO beim Tausch kein Verbrauch, bleibt der Zeitraum davor als Lücke sichtbar.
- Preise kommen unverändert mit. Die Mehrwertsteuer aus WISO wird nicht aufgeschlagen.
- Ein Faktor ungleich 1 wird bei Gas als Brennwert mit Zustandszahl 1 übernommen, sonst in den Arbeitspreis eingerechnet.

## Einspeisung

Für Photovoltaik gibt es die Art „Strom-Einspeisung“. Statt Kosten zeigt das Plugin dort die Vergütung. Ein Grundpreis,
zum Beispiel für die Zählermiete, wird davon abgezogen.

## So wird gerechnet

- Ein Stand gilt für den Beginn des Tages. Am letzten Tag eines Monats gilt er für das Monatsende, damit eine Ablesung am
  31.12. das Jahr abschließt. Gibt es auch einen Stand vom Monatsersten, bleiben beide an ihrem Tag.

- Zwischen zwei Ablesungen wird der Verbrauch gleichmäßig auf die Tage verteilt.
- Das laufende Jahr wird bis zum Ende geschätzt. Liegt für die restlichen Tage der Verbrauch des Vorjahres vor, dient er
  als Vorlage. Sonst gilt der bisherige Durchschnitt. Der ist bei Gas ungenau, weil im Winter mehr verbraucht wird.
- Ohne Kategorie zählt ein Abschlag je Monatserstem, also zwölf im Jahr. Bei elf Abschlägen stimmt das nicht genau.
- Mit einer Hibiscus-Kategorie zählen die gebuchten Zahlungen. Nachzahlungen und Erstattungen für das Vorjahr gehören
  dann in eine andere Kategorie, sonst verfälschen sie das Ergebnis. Gleiches gilt für zwei Zähler mit derselben Kategorie.

## Grenzen

- Zähler mit zwei Tarifen (HT/NT) sind nicht vorgesehen. Lege dafür zwei Zähler an.
- Der XML-Export von Hibiscus enthält die Zählerdaten nicht. Dafür gibt es „Alle Stände als CSV speichern“.

## Selbst bauen

`./build.sh <Jameica-Verzeichnis> <Hibiscus-Plugin-Verzeichnis>` mit JDK 17 oder neuer.
