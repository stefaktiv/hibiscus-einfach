# Änderungen

## 1.8.1 (Rückmeldungen aus dem Forum)
- **Namensabgleich (VoP):** Das Fenster „Namensabgleich des Empfängers“ und das Folgefenster
  „Änderungen speichern“ werden in der einfachen Ansicht vergrößert wie die PIN-/TAN-Fenster;
  die Tabellenspalten passen sich der großen Schrift an.
- **Fehler behoben – Empfängername wurde verändert:** Bisher ersetzte das Plugin vor dem Absenden
  Umlaute, „ß“ und „&“ („Müller & Söhne“ → „Mueller + Soehne“). Das verschlechterte den Namensabgleich
  der Bank. Jetzt gehen Name und Verwendungszweck unverändert hinaus; angeglichen werden nur
  typografische Zeichen („…“, Gedankenstrich, €). Nicht erlaubte Zeichen werden vor dem Absenden genannt.
- **Standardüberweisung ausdrücklich:** Das Plugin sendet normale Überweisungen. Echtzeitüberweisung
  optional mit `ueberweisung.echtzeit=true`; die Zusammenfassung zeigt dann „Art: Echtzeitüberweisung“.
- „&“ in Namen wird in Beschriftungen jetzt korrekt angezeigt (vorher verschluckt).

## 1.8.0 (Rückmeldungen aus dem Forum)
- **Suche** über der Umsatzliste: Name, Verwendungszweck, IBAN, Datum oder Betrag eingeben
  (z. B. „Müller“, „Müller 2025“, „345“). Durchsucht alle Umsätze des Kontos, auch ältere als der
  angezeigte Zeitraum. Zeigt Trefferzahl und Summe. „Müller“ findet auch „Mueller“ und umgekehrt.
  Strg+F springt ins Suchfeld, Esc oder „Suche beenden“ zeigt wieder die normale Liste.
- Überweisung: **Enter springt ins nächste Feld** (Empfänger → IBAN → Betrag → Verwendungszweck),
  Enter im Verwendungszweck öffnet die Prüfung.
- **„Helfer“ statt „Betreuer“** in allen Texten („Einstellungen (für Helfer)“).
- **Mehr Platz für die Umsatzliste:** Knöpfe einzeilig und niedriger („Dieses Konto abrufen“,
  „Alle Konten abrufen“, „Überweisung veranlassen“; Erklärungen als Tooltip), Briefumschlag und
  „Programm schließen“ in der Kontozeile statt in einer eigenen Zeile.
- **Großes Fenster für das Master-Passwort („Programmpasswort“)** beim Start, über den
  Jameica-Startparameter `-P`. Einrichtung in der Helfer-Ansicht unter
  „Einfache Ansicht → Großes Fenster für das Programmpasswort“. Bei Abbruch oder Problemen erscheint
  wie bisher das Jameica-Fenster. Mit `-P` bleibt „PIN-Eingaben permanent speichern“ möglich.

## 1.7.1
- Vorschläge bekannter Empfänger auch beim Tippen im IBAN-Feld (ab 4 Zeichen am Anfang der IBAN,
  ab 6 Zeichen auch mitten in der IBAN; Leerzeichen/Groß-/Kleinschreibung egal).
- Vorschlagslisten schließen sich, wenn man das Feld verlässt.

## 1.7.0 (Rückmeldungen aus dem Forum)
- Empfänger-Eingabe: ein einziges Feld mit Vorschlägen aus dem Adressbuch beim Tippen
  (Suche im Namen, auch mitten im Wort, und in der IBAN; Pfeiltasten + Enter; doppelte Einträge nur einmal).
- Nur ein abrufbares Konto: „Alle Konten abrufen“ entfällt; „Aktuelle Kontoumsätze holen“ holt dann
  auch die elektronischen Kontoauszüge (falls angeboten).
- „Programm schließen“ jetzt oben rechts; daneben ein Briefumschlag für die Nachrichten der Bank
  (rote Zahl = ungelesen) mit großem Nachrichtenfenster.
- PIN- und TAN-Fenster von Hibiscus werden in der einfachen Ansicht automatisch vergrößert
  (Schrift, Felder, Knöpfe, QR-/Matrix-Code); abschaltbar mit `dialoge.vergroessern=false`.

## 1.6.0
- Kontextmenü (rechte Maustaste) als eigenes Menü in großer Schrift statt des Systemmenüs.
- Knopf „Einstellungen (für Betreuer)“ in der einheitlichen Schrift.
- Suchfeld oben rechts in der einfachen Ansicht ausgeblendet (in der Betreuer-Ansicht weiter vorhanden).
- Kürzerer Tipp-Text in der Fußzeile.
- Build-Skript stellt Datum und Uhrzeit vor die Dateinamen (z. B. `2026-11-14_10.19_…`).

## 1.5.0
- Neue (ungelesene) Umsätze fett; Anzahl neuer Umsätze im Konto-Dropdown („– 2 neu“).
- Einmal angeklickt = gelesen. Rechte Maustaste und Original-Tastenkürzel: Alt+L (gelesen),
  Strg+Alt+L (ungelesen), Umschalt+Alt+L (alle gelesen). Gleicher Gelesen-Status wie in Hibiscus.
- Optionale Spalte „Geprüft“ (Standard aus), umschaltbar für den Betreuer im Navigationsbaum oder
  per `spalte.geprueft`; Alt+G / Strg+Alt+G wie im Original.
- Fenster startet maximiert; optional Vollbild (`fenster=vollbild`). Beim Wechsel in die
  Betreuer-Ansicht wird das Vollbild beendet.
- Zurück-Pfeil, Lesezeichen-Stern und Büroklammer in der einfachen Ansicht ausgeblendet.
- Knopf „Programm schließen“ mit rotem X (mit Sicherheitsfrage).
- Spaltenbreiten auch nach Maximieren/Vollbild korrekt (Linux/GTK).

## 1.4.0
- Neuer Knopf „Alle Konten abrufen (mit Kontoauszügen)“: Umsätze und Saldo aller aktiven
  Online-Konten sowie die elektronischen Kontoauszüge aller Konten, deren Bank sie anbietet –
  in einem Durchgang. Am Ende eine Meldung mit der Zahl neuer Kontoauszüge.
- Beim Abruf aller Konten keine Hibiscus-Rückfrage bei Fehlern einzelner Konten; das Plugin
  macht weiter und meldet am Ende, wie viele Konten nicht abgerufen werden konnten.
- Protokoll („Details …“) umfasst beim Abruf aller Konten alle Banken/Zugangsverfahren.
- Hinweis „Bitte warten“, wenn während eines laufenden Abrufs erneut ein Knopf gedrückt wird.
- Knöpfe zweizeilig beschriftet: „Kontoumsätze holen (dieses Konto)“,
  „Alle Konten abrufen (mit Kontoauszügen)“, „Überweisung veranlassen“.

## 1.3.0
- Erste öffentliche Version.
- Java-Paket umbenannt in `de.stefaktiv.hibiscus.einfach`. Einstellungen der Vorversion
  (Schriftgröße, zuletzt gewähltes Konto …) werden beim ersten Start automatisch übernommen.
- Lizenz (GPL-2.0-or-later) und Copyright-Vermerke ergänzt.
- Quellcode liegt zusätzlich in der .jar.
- Mindestversion: Jameica/Hibiscus 2.12.0 (getestete Versionen).

## 1.2.1
- Fehler behoben: Mit Jameica 2.12 startete die einfache Ansicht nicht (Symbolleiste gibt es
  dort noch nicht). Alle Eingriffe in die Oberfläche sind jetzt einzeln abgesichert.
- Überweisungsmaske funktioniert jetzt auch mit der IBAN-Bibliothek von Hibiscus 2.12.
- Sicherheitsnetz: Beim Beenden wird die Navigation wieder auf „sichtbar“ gestellt.

## 1.2.0
- Statusleiste (Datum/Kalender) und Symbolleiste in der einfachen Ansicht ausgeblendet.
- Konten alphabetisch sortiert.

## 1.1.0
- Statusfenster mit dem kompletten Protokoll unterdrückt; stattdessen eine einzige
  Statuszeile und ein Knopf „Details …“ mit dem Protokoll als Popup.

## 1.0.0
- Erste Version: Hauptansicht mit Kontoauswahl, Umsatzliste, „Aktuelle Kontoumsätze holen“,
  „Überweisung veranlassen“.
