# Hibiscus Einfach – seniorengerechte Oberfläche für Hibiscus

Ein inoffizielles Zusatz-Plugin für [Hibiscus](https://www.willuhn.de/products/hibiscus/)
([GitHub](https://github.com/willuhn/hibiscus)) / Jameica.

Gedacht für Menschen, die mit dem PC nicht so vertraut sind – z. B. Senioren, deren
Hibiscus von Angehörigen oder anderen Helfern eingerichtet wird. Nach dem Start erscheint statt
der normalen Hibiscus-Oberfläche **eine einzige, aufgeräumte Seite** mit großer Schrift
drei großen Knöpfen und einer Suche:

![Hauptansicht](docs/hauptansicht.png)

*(Screenshots mit erfundenen Testdaten unter Jameica 2.12.0 / Hibiscus 2.12.2.)*

> **Hinweis:** Dieses Plugin ist kein Bestandteil von Hibiscus oder Jameica und wird nicht
> von deren Autor (Olaf Willuhn) betreut. Fragen und Fehlermeldungen bitte an den Autor
> dieses Plugins (stefaktiv), nicht an den Hibiscus-Support.

## Funktionen

- **Konto-Auswahl** oben (Dropdown, alphabetisch sortiert), daneben groß der **Kontostand**
- Rechts daneben in derselben Zeile: **Briefumschlag** (Nachrichten der Bank; rote Zahl = ungelesene
  Nachrichten) und **„Programm schließen“** mit rotem X (mit Sicherheitsfrage).
- Darunter drei einzeilige Knöpfe; ihre Erklärungen erscheinen als Tooltip, wenn man mit der Maus darauf zeigt.
- Knopf **„Dieses Konto abrufen“**: ruft Umsätze und Saldo des gewählten Kontos ab.
  **Gibt es nur ein Konto**, heißt er „Aktuelle Kontoumsätze holen“, holt zusätzlich die elektronischen
  Kontoauszüge (wenn die Bank sie anbietet), und „Alle Konten abrufen“ entfällt.
- Knopf **„Alle Konten abrufen“**: ruft in einem Durchgang
  - Umsätze und Saldo **aller** aktiven Online-Konten ab und
  - die **elektronischen Kontoauszüge** aller Konten, deren Bank das laut Bankparametern anbietet
    (in Hibiscus selbst muss man dafür jedes Konto einzeln abrufen).

  Die Synchronisierungseinstellungen der einzelnen Konten werden dabei übergangen – es wird
  immer alles abgerufen. Am Ende steht z. B. „Alle Konten sind jetzt auf dem neuesten Stand.
  2 neue Kontoauszüge.“ Schlägt ein Konto fehl, macht das Plugin mit den übrigen weiter
  (statt wie Hibiscus nachzufragen) und meldet am Ende z. B. „Ein Konto konnte nicht abgerufen werden“.
  Die abgerufenen Kontoauszüge findet der Helfer in Hibiscus unter „Elektr. Kontoauszüge“.
- Knopf **„Überweisung veranlassen“**: einfache Überweisungsmaske
- Läuft gerade ein Abruf, erscheint bei einem weiteren Klick der Hinweis „Bitte warten“
  (statt dass scheinbar nichts passiert).
- **Suche** über der Umsatzliste, z. B. für „Wann und wie viel habe ich an Firma Müller überwiesen?“:
  Name, Verwendungszweck, IBAN, Datum oder Betrag eintippen. Gesucht wird in **allen** Umsätzen des
  Kontos, auch in älteren als dem angezeigten Zeitraum. Daneben stehen Trefferzahl und Summe
  („3 Treffer, zusammen −1.914,50 €“). Mehrere Wörter müssen alle vorkommen („Müller 2025“).
  Schreibweise egal: „Müller“ findet auch „Mueller“. `Strg+F` springt ins Suchfeld, `Esc` oder
  „Suche beenden“ zeigt wieder die normale Liste.
- **Umsatzliste**: Eingänge grün, Ausgaben rot, vorgemerkte Umsätze grau,
  Verwendungszweck ohne SEPA-Kürzel (EREF+, MREF+ …). Doppelklick zeigt alle Details groß an.
- **Neue (ungelesene) Umsätze sind fett gedruckt**; im Konto-Dropdown steht dazu z. B. „– 2 neu“.
  Ein Umsatz gilt als **gelesen, sobald er einmal angeklickt** wurde. Es gilt derselbe Gelesen-Status
  wie in Hibiscus selbst (`NeueUmsaetze`), beide Ansichten stimmen also überein.
- **Rechte Maustaste** auf einen Umsatz öffnet ein Menü in derselben großen Schrift wie der Rest der Seite: „Als gelesen markieren“, „Als ungelesen markieren“,
  „Alle als gelesen markieren“, „Alle Einzelheiten anzeigen“. Dazu die **Tastenkürzel aus Hibiscus**:
  `Alt+L` gelesen, `Strg+Alt+L` ungelesen, `Umschalt+Alt+L` alle gelesen.
- Optionale Spalte **„Geprüft“** (Standard: ausgeblendet, siehe Feineinstellungen) mit grünem Haken,
  Umschalten per Rechtsklick oder `Alt+G` / `Strg+Alt+G` wie im Original.
- **Eine einzige Statuszeile** statt des Jameica-Statusfensters: Während eines Bankvorgangs
  steht dort nur die jeweils letzte Meldung, am Ende eine klare Rückmeldung in Worten
  („Die Umsätze sind jetzt auf dem neuesten Stand.“).
- Knopf **„Details …“** neben der Statuszeile: zeigt das komplette Protokoll des letzten
  Bankvorgangs als Popup (mit „Text kopieren“ für den Helfer).
- Kleiner Knopf **„Einstellungen (für Helfer)“** unten rechts → nach Sicherheitsfrage die
  normale Hibiscus-Oberfläche. Zurück über das Menü **Einfache Ansicht → Einfache Ansicht öffnen**
  (`Alt+E`) oder den Eintrag „Einfache Ansicht“ in der Navigation.
- **PIN- und TAN-Fenster von Hibiscus werden automatisch vergrößert** (Schrift, Eingabefelder, Knöpfe,
  QR-/Matrix-Code; auch Auftragsfreigabe und Auswahl von TAN-Verfahren/-Medium), solange die einfache
  Ansicht aktiv ist. Hibiscus' eigene „+“/„−“-Knöpfe am QR-Code funktionieren weiterhin.
- **Nachrichten der Bank** (Briefumschlag): großes Fenster mit allen „System-Nachrichten“ der Bank
  (z. B. Wartungsarbeiten, Sicherheitshinweise – das sind keine Kontoauszüge); ungelesene oben und fett,
  beim Ansehen werden sie als gelesen markiert.
- Das Fenster startet **maximiert** (wahlweise im **Vollbild** ohne Titelleiste, siehe Feineinstellungen).
- In der einfachen Ansicht ausgeblendet: der grüne „Zurück“-Pfeil sowie Lesezeichen-Stern und
  Büroklammer oben rechts, das Suchfeld „Suche… (Strg+1)“ (dessen Ergebnisse erscheinen im
  unterdrückten Statusfenster, es wäre dort also wirkungslos); Navigationsbaum, Statusleiste (Datum/Kalender),
  Statusfenster und – bei neueren Jameica-Versionen – die Symbolleiste.

Bewusst **nicht** enthalten: Terminüberweisungen, Daueraufträge, Lastschriften, Auswertungen.
Dafür gibt es weiterhin die normale Hibiscus-Oberfläche.

![Suche](docs/suche.png)

![Protokoll](docs/protokoll.png)

## Überweisung

![Überweisung](docs/ueberweisung.png)

- **Ein Feld „Empfänger“**: beim Tippen erscheinen darunter passende gespeicherte Empfänger aus dem
  Hibiscus-Adressbuch (Suche auch mitten im Namen und in der IBAN, z. B. „Dia“ → „Diakoniewerk …“,
  „Beispiel-Diavortrag …“). Auswahl per Klick oder Pfeiltasten + Enter füllt Name und IBAN.
- **Auch im IBAN-Feld** werden beim Tippen bekannte Empfänger vorgeschlagen: ab 4 Zeichen, wenn die IBAN
  so beginnt (z. B. „DE89“), ab 6 Zeichen auch mitten in der IBAN (z. B. ein Teil der Kontonummer).
  Leerzeichen und Groß-/Kleinschreibung spielen keine Rolle. Verlässt man das Feld, verschwindet die Liste.
- Bei Eingabe der IBAN erscheint sofort der **Name der Bank** (bzw. ein Hinweis, falls die
  IBAN falsch ist); die BIC wird automatisch ermittelt
- **Enter** springt ins nächste Feld (Empfänger → IBAN → Betrag → Verwendungszweck); Enter im
  Verwendungszweck öffnet die Prüfung. Ist eine Vorschlagsliste offen und ein Eintrag markiert,
  übernimmt Enter diesen Eintrag.
- Betrag darf als `25`, `25,50`, `1.234,56` oder `25.50` eingegeben werden
- **Große Zusammenfassung zur Kontrolle** vor dem Absenden:

![Bestätigung](docs/bestaetigung.png)

- Liegt der Betrag über dem in Hibiscus eingestellten **Überweisungslimit**
  (Hibiscus → Einstellungen), erscheint eine zusätzliche Warnung inkl. Hinweis auf
  Betrugsmaschen am Telefon/per SMS. Tipp: Limit z. B. auf 500 € setzen.
- Name und Verwendungszweck gehen **genau so an die Bank, wie sie eingegeben wurden** (Umlaute,
  „ß“ und „&“ sind erlaubt). Nur typografische Zeichen aus Rechnungen/Kopien werden angeglichen
  („…“ → '…', Gedankenstrich → -, € → EUR). Zeichen, die bei SEPA nicht erlaubt sind (z. B. # oder !),
  werden vor dem Absenden genannt.
- Es wird eine **normale (Standard-)Überweisung** gesendet. Echtzeitüberweisung nur, wenn der Helfer
  `ueberweisung.echtzeit=true` einstellt (siehe Feineinstellungen); die Zusammenfassung zeigt das dann an.
- Meldet die Bank beim **Namensabgleich** eine Abweichung, erscheint das Hibiscus-Fenster dazu in der
  einfachen Ansicht ebenfalls vergrößert:

![Namensabgleich](docs/namensabgleich.png)

- Neue Empfänger werden (abschaltbar) ins Adressbuch übernommen.
- Die eigentliche Übertragung inkl. **PIN/TAN bzw. Chipkarte** läuft unverändert über Hibiscus.

## Installation

Voraussetzungen: **Jameica 2.12.0 und Hibiscus 2.12.0 oder neuer**; Hibiscus ist fertig
eingerichtet (Bank-Zugang, Konten – am besten mit sprechender Bezeichnung wie „Girokonto“).

1. Jameica starten, **Datei → Plugins online suchen...** → Knopf **„Plugin manuell installieren...“**
   → `…_hibiscus.einfach-1.8.1.zip` wählen (alle Dateien beginnen mit Datum und Uhrzeit, z. B. `2026-11-14_10.19_`).
   Alternativ den ZIP-Inhalt (Ordner `hibiscus.einfach`) nach `~/.jameica/plugins/` entpacken
   (Windows: `C:\Users\<Name>\.jameica\plugins\`).
2. Jameica neu starten → die einfache Ansicht erscheint automatisch.
3. Empfehlung: Fenster einmal maximieren – Jameica merkt sich das.

**Deinstallation:** über Datei → Plugins online suchen... → Plugin „hibiscus.einfach“ deinstallieren.
Hibiscus selbst und alle Bankdaten bleiben unverändert.

## Großes Fenster für das Master-Passwort („Programmpasswort“)

![Programmpasswort](docs/passwort.png)

Jameica fragt beim Start nach dem Master-Passwort, und zwar **bevor** Plugins geladen werden. Dieses
Plugin kann das kleine Jameica-Fenster deshalb nicht direkt verändern. Jameica kennt aber den
Startparameter `-P <befehl>`: Der Befehl liefert das Passwort. Das Plugin bringt dafür ein eigenes,
großes Fenster mit („Bitte geben Sie Ihr Programmpasswort ein.“, Schriftgröße wie in der einfachen
Ansicht, Hinweis bei eingeschalteter Feststelltaste, „Passwort beim Tippen anzeigen“).

Einrichtung (in der Helfer-Ansicht): **Einfache Ansicht → Großes Fenster für das Programmpasswort**
→ „Startdatei anlegen“. Das Plugin legt im Jameica-Benutzerordner eine kleine Datei an
(`programmpasswort.bat` unter Windows, sonst `programmpasswort.sh`) und zeigt, was in der
Verknüpfung ergänzt werden muss, z. B.:

```
"C:\Program Files\Jameica\jameica-win64.exe" -P C:\Users\Benutzer\.jameica\programmpasswort.bat
```

Mit „Fenster ausprobieren“ lässt sich das Fenster vorher testen (das Passwort wird dabei nur geprüft).

- Das Fenster prüft das Passwort selbst, und zwar so wie Jameica: Es versucht, den Jameica-Schlüsselspeicher
  (`cfg/jameica.keystore`) damit zu öffnen. Erst ein richtiges Passwort wird an Jameica weitergegeben.
- Bei **Abbruch**, nach fünf falschen Versuchen oder bei einem Problem erscheint wie bisher das normale
  Jameica-Fenster. Schlechter als vorher kann es also nicht werden.
- Anders als mit `-p <passwort>` bleibt mit `-P` in Hibiscus die Einstellung
  **„PIN-Eingaben permanent speichern“** möglich.
- Die Bezeichnung lässt sich mit `passwort.bezeichnung` ändern (siehe unten).
- **Einschränkungen:** Der Pfad zur Startdatei darf kein Leerzeichen enthalten (Jameica trennt den Befehl
  an Leerzeichen). Unter Windows noch nicht getestet.

## Feineinstellungen für den Helfer

Datei `~/.jameica/cfg/de.stefaktiv.hibiscus.einfach.gui.Stil.properties`
(ggf. selbst anlegen; Jameica vorher beenden):

| Schlüssel         | Standard | Bedeutung                                                    |
|-------------------|----------|--------------------------------------------------------------|
| `schrift.groesse` | `16`     | Grundschriftgröße in Punkt (Knöpfe/Überschriften entsprechend größer) |
| `umsaetze.tage`   | `180`    | Wie viele Tage zurück Umsätze angezeigt werden               |
| `autostart`       | `true`   | `false` = beim Start normale Hibiscus-Oberfläche zeigen      |
| `fenster`         | `maximiert` | `maximiert`, `vollbild` (ohne Titelleiste und Windows-Taskleiste; Beenden dann über „Programm schließen“) oder `normal` |
| `spalte.geprueft` | `false`  | Spalte „Geprüft“ in der Umsatzliste anzeigen                  |
| `dialoge.vergroessern` | `true` | PIN-/TAN-Fenster und Namensabgleich (VoP) von Hibiscus in der einfachen Ansicht vergrößern |
| `ueberweisung.echtzeit` | `false` | `true` = Überweisungen als Echtzeitüberweisung senden (nur wenn die Bank sie anbietet – Hibiscus prüft das nicht vorher) |
| `passwort.bezeichnung` | `Programmpasswort` | Bezeichnung im großen Passwort-Fenster beim Start |

Die Spalte „Geprüft“ lässt sich auch ohne Datei umschalten: in der Helfer-Ansicht im
Navigationsbaum unter **Einfache Ansicht → Spalte "Geprüft" ein-/ausblenden**.

**Wichtig für „gelesen erst nach Anklicken“:** Hibiscus markiert standardmäßig beim Beenden
*alle* Umsätze als gelesen. Damit neue Umsätze fett bleiben, bis sie angeklickt wurden, in
Hibiscus unter **Umsätze → Werkzeug-Symbol oben rechts** den Haken bei
„Umsätze beim Beenden als gelesen markieren“ entfernen.

Nur aktive Konten werden angeboten. Als Kontoname dient die in Hibiscus vergebene
**Bezeichnung**, plus die letzten vier Stellen der IBAN.

Weitere sinnvolle Hibiscus-Einstellungen: Synchronisierungsoptionen des Kontos
(„Umsätze abrufen“, „Saldo abrufen“) aktivieren, Überweisungslimit setzen.
Unter Windows hilft zusätzlich eine höhere Anzeigeskalierung (z. B. 125 %).

## Wichtige Hinweise

- **Getestet** mit Jameica 2.12.0 / Hibiscus 2.12.2 unter Linux, mit Testdaten und simulierten
  Bankvorgängen (Version 1.8.1 zusätzlich gegen den Hibiscus-Entwicklungsstand kompiliert). **Nicht getestet:**
  echte Bankverbindung, echte TAN/Chipkarte, Windows (auch das große Passwort-Fenster nur unter Linux),
  der Namensabgleich mit einer echten Bankantwort. Bitte vor dem Einsatz einmal selbst einen echten
  Umsatzabruf, einen „Alle Konten“-Abruf und eine kleine Testüberweisung durchführen.
- **Eigene Bestätigung bei Überweisungen:** Die einfache Maske ersetzt den Hibiscus-eigenen
  Bestätigungsdialog durch eine eigene, große Zusammenfassung. Überweisungen werden immer
  sofort (Termin = heute) ausgeführt. PIN/TAN bzw. Chipkarte laufen unverändert über Hibiscus.
- **Abruf aller Konten:** Während dieses Abrufs ersetzt das Plugin die Hibiscus-Rückfrage
  „Synchronisierung fehlgeschlagen. Möchten Sie den Vorgang dennoch fortsetzen?“ durch ein
  automatisches „Ja“ und zählt den Fehler (technisch: der Hibiscus-Empfänger der Queue
  `hibiscus.sync.error` wird vorübergehend ab- und danach wieder angemeldet). Klappt das nicht,
  erscheint die normale Hibiscus-Frage.
- **Namensabgleich (Verification of Payee):** Seit Hibiscus 2.12.2 meldet die Bank, ob der
  Empfängername zum Konto passt. Das Fenster „Namensabgleich des Empfängers“ wird in der einfachen
  Ansicht vergrößert. Einen Namensvorschlag gibt es nur bei „Beinahe Übereinstimmung“; bei
  „Keine Übereinstimmung“ nennt die Bank den Kontoinhaber nicht. Wählt man „Änderungen übernehmen
  und abbrechen“, bleibt die Überweisung mit dem korrigierten Namen in Hibiscus (Helfer-Ansicht,
  SEPA-Überweisungen) liegen und muss dort gesendet werden – einfacher: in der einfachen Ansicht
  die Überweisung mit dem vorgeschlagenen Namen neu eingeben.
- **PIN-/TAN-Fenster:** Diese Fenster gehören zu Hibiscus. Das Plugin erkennt sie beim Öffnen am
  Fenstertitel und vergrößert sie nur; der Inhalt bleibt unverändert. Getestet mit PIN-Fenster und
  QR-Code-Fenster (photoTAN/chipTAN QR); andere TAN-Fenster (Flicker, pushTAN-Freigabe) werden
  ebenfalls erkannt, sind aber noch nicht mit echter Bank getestet.
- **Eingriffe in Jameica-Interna:** Zum Ausblenden von Statusleiste, Symbolleiste und
  Statusfenster greift das Plugin per Reflection auf interne Teile von Jameica zu. Jeder
  dieser Schritte ist abgesichert; schlägt einer bei einer künftigen Version fehl, bleibt das
  betreffende Element einfach sichtbar – die einfache Ansicht funktioniert trotzdem.
- **Navigation:** Das Plugin schaltet die Jameica-Einstellung „Navigation ausblenden“ um und
  setzt sie beim Beenden zurück. Läuft das Plugin einmal nicht, erscheint so die normale
  Hibiscus-Oberfläche mit Navigation.
- **Datenschutz:** Das Plugin baut keine eigenen Netzwerkverbindungen auf und protokolliert keine
  Bankdaten. Es schreibt nur seine Einstellungsdatei und – nur auf Knopfdruck des Helfers – die
  Startdatei für das große Passwort-Fenster. Ein Programm startet es nur bei „Fenster ausprobieren“.
- **Großes Passwort-Fenster:** Es läuft als eigener kleiner Java-Prozess vor Jameica. Das Passwort wird
  nur über die Ausgabe an Jameica übergeben (wie bei jedem `-P`-Befehl), nicht gespeichert und nicht protokolliert.
- **Entstehung:** Der Code wurde mit Unterstützung einer KI (Claude von Anthropic) erstellt.
  Rückmeldungen und Verbesserungsvorschläge sind willkommen.

## Häufige Fragen

**Kann man die PIN dauerhaft speichern, damit sie nicht jedes Mal abgefragt wird?**
In Hibiscus unter *Einstellungen → Grundeinstellungen → Sicherheit → „PIN-Eingaben permanent speichern
(nur bei PIN/TAN)“*. Das geht nur bei PIN/TAN-Zugängen (z. B. chipTAN, bei dem der Kartenleser die TAN
erzeugt), nicht bei einer HBCI-Chipkarte, deren PIN am Leser eingegeben wird. Die Option ist gesperrt,
wenn das Master-Passwort per Startparameter `-p` oder `-w` übergeben wird; mit `-P` bleibt sie möglich.
Die TAN für Überweisungen ist immer nötig.

**Geht der Start ganz ohne Master-Passwort-Eingabe?**
Ja, mit `-P` und einem eigenen kleinen Skript, das nur das Passwort ausgibt. Das wirkt wie `-p`, aber
„PIN permanent speichern“ bleibt möglich. Nachteil: Das Passwort steht im Klartext in einer Datei –
wer Zugriff auf den Rechner hat, kann es lesen.

**Gibt es eine Anmeldung per Windows Hello?**
Ein fertiges Plugin dafür ist nicht bekannt. Denkbar wäre es über `-P`: Das Master-Passwort wird mit der
Windows-Verschlüsselung (DPAPI) an das Windows-Konto gebunden. Das ist noch nicht umgesetzt (siehe Ideen).

**Warum meldet der Namensabgleich „Keine Übereinstimmung“, aber ohne Vorschlag?**
Einen Namensvorschlag liefert die Bank nur bei „Beinahe Übereinstimmung“. Bei „Keine Übereinstimmung“
nennt sie den Kontoinhaber aus Datenschutzgründen nicht. Häufige Ursachen: Gemeinschaftskonten oder Firmen,
deren Konto anders heißt als auf der Rechnung. Bis Version 1.8.0 hat außerdem das Plugin selbst Umlaute
und „&“ im Namen umgewandelt; das ist seit 1.8.1 behoben.

**Erkennt Hibiscus, ob die Bank Echtzeitüberweisungen anbietet?**
Nein. Hibiscus sendet den Auftrag als Echtzeitüberweisung und meldet einen Fehler, wenn die Bank sie nicht
unterstützt. Die normale Hibiscus-Maske „Neue SEPA-Überweisung“ legt seit Hibiscus 2.12 neue Aufträge
standardmäßig als Echtzeitüberweisung an (dort im Auftrag abwählbar). Dieses Plugin sendet normale
Überweisungen; Echtzeit nur mit `ueberweisung.echtzeit=true`.

**Sind die „Nachrichten der Bank“ (Briefumschlag) die Kontoauszüge?**
Nein. Das sind Textmitteilungen der Bank (Wartung, Sicherheitshinweise …). Elektronische Kontoauszüge
holt „Alle Konten abrufen“ bzw. bei nur einem Konto „Aktuelle Kontoumsätze holen“; ansehen kann man sie
in Hibiscus unter „Elektr. Kontoauszüge“.

**Wo finde ich den Quellcode in der installierten Version?**
Die `hibiscus.einfach.jar` ist ein ZIP-Archiv; die `.java`-Dateien liegen direkt mit darin.

## Ideen und offene Punkte

Rückmeldungen und Erfahrungsberichte sind willkommen – vor allem Tests mit echter Bank und unter Windows.

- [ ] Großes Passwort-Fenster unter Windows testen (Verknüpfung mit `-P …\programmpasswort.bat`)
- [ ] Start per Windows Hello (über `-P`, Master-Passwort per DPAPI an das Windows-Konto gebunden)
- [ ] Knopf zum Anzeigen der elektronischen Kontoauszüge direkt in der einfachen Ansicht
- [ ] Den Jameica-Hinweisbalken oben (grün/rot) in der einfachen Ansicht ausblenden
- [ ] Optional: Echtzeitüberweisung je Konto einstellbar statt global

## Selbst bauen

```bash
./build.sh /pfad/zu/jameica ~/.jameica/plugins/hibiscus
```

Erzeugt `dist/<Datum>_<Uhrzeit>_hibiscus.einfach-<version>.zip` (zum Installieren) und
`dist/<Datum>_<Uhrzeit>_hibiscus.einfach-<version>-src.zip` (Quellcode), z. B.
`2026-12-30_15.14_hibiscus.einfach-1.8.1.zip`. Den Zeitstempel kann man mit `STAMP=… ./build.sh …` vorgeben. Benötigt ein JDK 17+.
Der Quellcode liegt zusätzlich in der `hibiscus.einfach.jar` (wird von Jameica ignoriert).

## Technik (kurz)

- `HauptView` / `UeberweisungView`: eigene Jameica-Views mit reinem SWT und großen Schriften (`Stil`)
- Abruf: `de.willuhn.jameica.hbci.gui.action.KontoFetchUmsaetze`
- Überweisung: `AuslandsUeberweisung` (SEPA, `setInstantPayment(false)` außer bei `ueberweisung.echtzeit=true`)
  + `SynchronizeJobSepaUeberweisung` über die Hibiscus-SyncEngine; Prüfung der Zeichen gegen
  `HBCIProperties.HBCI_SEPA_VALIDCHARS`
- Große Hibiscus-Fenster: `DialogLupe` erkennt PIN-/TAN-Fenster und den Namensabgleich (`VoPResultDialog`)
  am Titel und vergrößert Schrift, Knöpfe, Tabellenspalten und QR-Code
- Abruf aller Konten: `AlleKontenAbrufen` erzeugt pro Konto `SynchronizeJobKontoauszug` (force) und – falls
  `backend.supports(...)` – `SynchronizeJobKontoauszugPdf` (force), gruppiert nach Backend, Ausführung über
  `de.willuhn.jameica.hbci.gui.action.Synchronize`; Ende über Queue `hibiscus.syncengine.status`;
  `FehlerWeiter` beantwortet währenddessen Fehler-Rückfragen
- Rückmeldung: Listener auf Queue `hibiscus.sync.status`
- Statusfenster: `BankProtokoll` versteckt das Jameica-Snapin (nur in der einfachen Ansicht),
  liest dessen Protokoll mit und liefert die letzte Zeile; `ProtokollDialog` zeigt den Volltext
- IBAN/BIC: `IbanHilfe` – funktioniert mit der IBAN-Bibliothek von Hibiscus 2.12 (obantoo)
  und der neueren (iban-commons)
- Autostart: `SystemMessage.SYSTEM_STARTED`
- Suche: alle Umsätze des Kontos (`Konto.getUmsaetze()`), einmal je Konto als Suchtext aufbereitet, Filter im Speicher
- Passwort-Fenster: `passwort.Programmpasswort` (nur Swing, keine Jameica-Klassen), Prüfung per
  `KeyStore.getInstance("JKS").load(…)` wie `SSLFactory` in Jameica; Einrichtung über `gui.PasswortFenster`

## Lizenz

Copyright (c) 2026 stefaktiv

Freie Software unter der **GNU General Public License, Version 2 oder später**
(GPL-2.0-or-later) – wie Hibiscus und Jameica selbst. Lizenztext: [LICENSE](LICENSE), Hinweise: [NOTICE](NOTICE).
Ohne jede Gewährleistung.
