# Hibiscus Haushalt 0.14.0

Plugin für Jameica/Hibiscus mit vier Teilen: regelmäßige Zahlungen, Budgets, aufgeteilte Umsätze (Splitbuchungen)
und Zählerstände (Strom, Einspeisung, Wasser, Gas und andere). Auf Wunsch zeigt es alles in einer Ansicht, die wie WISO Mein
Geld aufgebaut ist. PayPal-Konten und die Amazon Visa lassen sich abrufen. Umsätze und Zählerstände aus WISO Mein Geld lassen sich übernehmen.
Lizenz: GPL-2.0-or-later, Copyright (c) 2026 stefaktiv. Was noch fehlt, steht in der [To-do-Liste](TODO.md).

WISO Mein Geld ist ein Produkt der Buhl Data Service GmbH. Das Plugin stammt nicht von dort und hat mit dem Hersteller nichts zu tun.

## Installieren

1. Datenbank sichern. Bei MariaDB geht das mit `mariadb-dump`, nicht mit der Sicherung in Jameica.
2. In Jameica unter „Datei > Einstellungen > Plugins“ das Plugin manuell aus der ZIP-Datei installieren.
3. Jameica neu starten. In der Navigation erscheint „Haushalt“.

Eine ältere Version des Plugins ersetzt du genauso. Deine Daten bleiben erhalten.

Beim ersten Start legt das Plugin eigene Tabellen in der Hibiscus-Datenbank an. Ihre Namen beginnen mit `haushalt_`. Der
Datenbank-Benutzer braucht dafür die Rechte CREATE und REFERENCES, auch beim Wechsel von einer älteren Version.
In die Tabellen von Hibiscus schreibt das Plugin, wenn du Umsätze aus WISO übernimmst, für die Kategorie „Splitbuchung“
bei aufgeteilten Umsätzen und beim Abruf von PayPal und Amazon Visa. Der Block eines Kontos in der WISO-Ansicht ist die „Gruppe“ des Kontos in Hibiscus.

## WISO-Ansicht

Oben im Menü „WISO-Ansicht > WISO-Ansicht öffnen“ oder Alt+W. Nach einem Neustart erscheint sie von selbst wieder, bis du links
auf „Normale Ansicht“ klickst. An Hibiscus ändert sie nichts, nur die Leiste links ist eine andere.

- **Übersicht:** Die Startseite zeigt die Konten in Blöcken mit Stand und Summe. Ein Klick auf ein Konto öffnet seine Buchungen.
  „Kontenblock hinzufügen“ legt einen Block mit ausgewählten Konten an. Das Symbol rechts oben im Block ändert die Konten, verschiebt
  ihn oder benennt ihn um.
- **Ausblenden:** „Konten ausblenden“ nimmt Konten aus der WISO-Ansicht und auf Wunsch auch aus dem Abruf. Dafür schaltet das Plugin
  in den Synchronisierungsoptionen dieser Konten Saldo und Umsätze ab. Blendest du sie wieder ein, gilt die alte Einstellung.
- **Kontosaldenverlauf:** Ein Block zeigt den gemeinsamen Stand ausgewählter Konten über die Zeit. Konten, Zeitraum und Name stellst
  du über das Symbol rechts oben ein. „Saldenverlauf hinzufügen“ legt weitere an. Der Verlauf ist vom heutigen Stand aus
  zurückgerechnet. Fehlen Umsätze, zum Beispiel bei einem Depot, gilt für die ganze Zeit der heutige Stand.
- **Buchungen:** Oben wählst du Konto, Zeitraum und Einträge (alle, ohne Kategorie, Splitbuchungen). Die Suche durchsucht
  Name, Verwendungszweck, Kategorie, Notiz und Betrag. Splitbuchungen lassen sich aufklappen. Für „Kategorie zuweisen“ dürfen
  mehrere Buchungen markiert sein. Die rechte Maustaste öffnet das gewohnte Menü von Hibiscus.
- Ist das Plugin „Hibiscus Einfach“ beim Start aktiv, hat es Vorrang.

## Regelmäßige Zahlungen

1. „Haushalt > Regelmäßige Zahlungen > Vorschläge ansehen“ zeigt, was das Plugin in den Umsätzen der letzten drei Jahre
   gefunden hat. Haken setzen und übernehmen oder ausblenden.
2. Fehlt etwas, in der Umsatzliste von Hibiscus mit der rechten Maustaste „Regelmäßige Zahlung > Neu anlegen“ wählen.

Neue Umsätze ordnet das Plugin selbst zu. Es zählt der Zahlungspartner: erst Gläubiger-ID und Mandat, dann die IBAN, dann
der Name. Der Name darf anders geschrieben oder abgeschnitten sein. Weichen Betrag oder Termin ab, bleibt die Zuordnung
bestehen und der Status weist darauf hin:

- **Betrag geändert:** Die letzte Zahlung weicht um mehr als 15 % ab. Mit einem Klick gilt künftig der neue Betrag.
- **überfällig:** Sieben Tage nach dem Termin fehlt die Zahlung noch.
- **bleibt aus:** Mehrere Termine in Folge fehlen. Die Zahlung zählt nicht mehr in den Summen.
- **Konto nicht aktuell:** Die Umsätze des Kontos wurden seit dem Termin nicht abgerufen.

Beide Grenzen lassen sich je Zahlung unter „Erkennung“ ändern. Eine falsche Zuordnung löst du bei der Zahlung mit „Gehört
nicht dazu“. In der Umsatzliste kannst du Umsätze auch von Hand zuordnen.

- Ist der Zahlungspartner nur am Namen erkannt, muss der Betrag oder der Termin passen.
- Bei Zahlungsdiensten wie PayPal sucht das Plugin den Händler im Verwendungszweck.
- „Nur zuordnen, wenn der Betrag passt“ hilft, wenn du beim selben Händler auch unregelmäßig einkaufst.
- Umbuchungen zwischen eigenen Konten schlägt das Plugin nicht vor. Vorgemerkte Umsätze zählen erst nach der Buchung.
- Rückbuchungen erkennt das Plugin nicht. Eine zurückgegebene Lastschrift gilt weiter als bezahlt.

## Budgets

Unter „Haushalt > Budgets“ legst du je Hibiscus-Kategorie einen Betrag im Monat oder im Kalenderjahr fest. Unterkategorien
zählen mit, Erstattungen mindern die Ausgaben. „Noch erwartet“ enthält die regelmäßigen Zahlungen, die im laufenden Zeitraum
noch fehlen. Ein Budget gilt immer in der aktuellen Höhe, auch wenn du einen früheren Monat ansiehst.

## Umsätze aufteilen (Splitbuchungen)

Hibiscus kennt je Umsatz nur eine Kategorie. Dieses Plugin teilt einen Umsatz auf mehrere auf, zum Beispiel die Sammelabbuchung
einer Versicherung.

1. In der Umsatzliste von Hibiscus mit der rechten Maustaste „Auf Kategorien aufteilen“ wählen.
2. Für jeden Teil Kategorie und Betrag eintragen. Der Rest wird jeweils vorgeschlagen.
3. Geht die Summe auf, „Aufteilung speichern“ wählen.

- **Regeln:** Nach dem Speichern macht „Regel daraus machen“ aus der Aufteilung eine Regel. Danach teilt das Plugin passende
  Umsätze beim Start und nach jedem Abruf von selbst auf. Alle Regeln stehen unter „Haushalt > Regeln zum Aufteilen“.
- **Geänderter Betrag:** Passt der Gesamtbetrag nicht zur Regel, bleibt der Umsatz ungeteilt und steht unter „Aufteilungen
  prüfen“. Dort die Teile anpassen und mit „Regel anpassen“ übernehmen. Alternativ bekommt ein Teil der Regel „der Rest“: Er nimmt
  auf, was nach allen festen Beträgen übrig bleibt. Dann wird nur geprüft, wenn die festen Beträge höher sind als die Abbuchung.
- **Ohne Regel:** „Aufteilungen prüfen“ schlägt auch Umsätze vor, die zu einer früheren Aufteilung passen: bei gleichem Betrag
  und gleichem Partner, bei geändertem Betrag nur mit gleicher Gläubiger-ID und gleichem Mandat.
- Hebst du eine Aufteilung auf oder wählst „Nicht aufteilen“, lassen Regeln und Vorschläge den Umsatz in Ruhe.
- **Auswerten:** „Haushalt > Summen je Kategorie“ zeigt Einnahmen und Ausgaben eines Jahres oder Monats. Dort, bei den
  Budgets und bei den Zahlungen eines Zählers zählt jeder Teil in seiner Kategorie.
- Der Umsatz selbst bleibt unverändert, damit Hibiscus ihn beim Abruf wiedererkennt. Die Auswertungen von Hibiscus zeigen ihn
  nicht geteilt. In der Umsatzliste steht die Aufteilung in der Spalte „Aufgeteilt in“ ganz rechts.
- Ein aufgeteilter Umsatz ohne eigene Kategorie bekommt in Hibiscus die Kategorie „Splitbuchung“, wie in WISO. Sie ist dort von den
  Auswertungen ausgenommen, denn es zählen die Kategorien der Teile. Nach dem Aufheben ist die Kategorie wieder weg.
- Die Spalte erscheint mit der ersten Aufteilung. Hast du die Spalten der Umsatzliste umgestellt, musst du das einmal wiederholen.
- Wird ein Umsatz in Hibiscus gelöscht, ist auch seine Aufteilung weg. Ändert sich sein Betrag, zählt sie erst wieder, wenn die
  Summe stimmt.

## PayPal

Das Plugin ruft Stand und Umsätze eines PayPal-Kontos ab, in ein eigenes Konto in Hibiscus. Es nutzt die ältere Schnittstelle mit
API-Benutzername, API-Passwort und Signatur. PayPal führt sie als veraltet und schaltet sie nicht für jedes Privatkonto frei.
Für Geschäftskonten gibt es auch das Plugin `hibiscus.paypal`, das die neuere Schnittstelle nutzt.

1. „Haushalt > PayPal einrichten“ öffnen. Dort steht, wie du an die drei Zugangswerte kommst. Hast du sie schon für ein anderes
   Programm erzeugt, gelten sie auch hier.
2. Werte eintragen und „Verbindung testen“ wählen.
3. „Neues Konto anlegen“ stehen lassen oder ein Offline-Konto auswählen, in dem schon PayPal-Umsätze stehen. Dann „Speichern“.
4. Umsätze abrufen wie bei jedem anderen Konto. „Alle Konten abrufen“ nimmt PayPal mit.

- Jameica speichert die Zugangsdaten verschlüsselt auf dem Rechner, nicht in der Datenbank. Auf einem zweiten Rechner gibst du sie
  noch einmal ein. Löschst du das Konto, lösche vorher auch die Zugangsdaten.
- Der erste Abruf kann einige Minuten dauern. Artikel und Betreff kommen bei den 500 jüngsten neuen Zahlungen mit.
- Emojis in Namen und Texten lässt das Plugin weg, weil ältere Datenbanken sie nicht speichern.
- Gebucht wird der Betrag nach Abzug der PayPal-Gebühr. Die Gebühr steht im Verwendungszweck.
- Bei Zahlungen in fremder Währung zählt die Umrechnung in Euro. Name und fremder Betrag stehen dabei.
- Offene, abgelehnte und nur reservierte Zahlungen kommen nicht mit. Sobald PayPal sie bucht, holt das Plugin sie nach, bis 30 Tage
  vor dem letzten Abruf.
- Doppelte Umsätze verhindert der Transaktionscode. Umsätze ohne Code, zum Beispiel aus WISO, gelten als dieselbe Zahlung, wenn der
  Betrag gleich ist und höchstens drei Tage dazwischenliegen.
- **Umsätze aus WISO:** Dieselbe Zahlung erkennt das Plugin am Transaktionscode, auch wenn WISO die Gebühr getrennt bucht.
  Automatische Ausgleichsbuchungen von WISO übernimmt es mit. PayPal liefert nicht jede Bewegung, und ohne den Ausgleich stimmt der
  Kontostand früherer Tage nicht. Nach dem Übernehmen rechnet das Plugin die Stände aller Umsätze dieses Kontos neu.
- Passt der Stand von PayPal nicht zu den abgerufenen Umsätzen, steht das als Warnung im Protokoll des Abrufs.
- Bezahlst du über PayPal mit Lastschrift, steht die Ausgabe im PayPal-Konto und der Ausgleich als Umbuchung in beiden Konten.

## PayPal-Zahlungen verknüpfen

Was du mit PayPal bezahlst, steht im PayPal-Konto und noch einmal als Abbuchung auf dem Girokonto. „Haushalt > PayPal-Zahlungen
verknüpfen“ findet zusammengehörige Buchungen und lässt sie in den Auswertungen des Plugins nur einmal zählen.

- **Erkennung:** Gleicher Betrag, Abbuchung höchstens zehn Tage nach der Zahlung, und der Händler steht im Text der Abbuchung. Passen
  nur Betrag und Datum, fragt das Plugin nach. Eine gemeinsame Nummer liefern Bank und PayPal nicht. Unterschiede wie „Ö“, „Oe“ und
  „O“ oder „&“ und „+“ stören nicht.
- **Geld an Freunde:** Nennt die Abbuchung keinen Händler, reicht ein eindeutiger Betrag. Gibt es mehrere gleich hohe Zahlungen, schlägt
  das Plugin sie der Reihe nach vor, und du entscheidest. Kommt auch ein Einkauf infrage, hat die andere Zahlung Vorrang. PayPal
  beschreibt die „Art“ nicht genau. „Anzeigen > Auswertung nach Art bei PayPal“ zeigt, was sie bei deinen Zahlungen bedeutet.
- **Abbuchungskonto:** Unter „PayPal bucht ab von“ legst du das Girokonto fest. Andere Konten bleiben dann außen vor.
- **Nur einmal:** Jede Buchung gehört zu höchstens einer Verknüpfung. Verknüpfte schlägt das Plugin nicht noch einmal vor.
- **Was zählt:** die Abbuchung mit ihrer Kategorie. Hat nur die PayPal-Zahlung eine Kategorie, zählt diese. Die andere Seite und
  die Einzahlung bei PayPal bekommen die Kategorie „Verknüpfte Zahlung“, die Hibiscus nicht auswertet.
- Haben beide Seiten schon eine Kategorie, bleiben beide. In den Auswertungen von Hibiscus selbst zählt die Zahlung dann weiter doppelt.
- **Automatisch:** Auf Wunsch verknüpft das Plugin nach jedem Abruf, was sicher zusammengehört.
- In der WISO-Ansicht lassen sich verknüpfte Buchungen aufklappen. Die Suche findet eine Abbuchung auch über den Artikel bei PayPal.
- **Von Hand:** In der Umsatzliste beide Buchungen markieren, rechte Maustaste, „Dieselbe Zahlung auf zwei Konten“. Das geht auch mit einer
  Abbuchung für mehrere Zahlungen, zum Beispiel bei einer Kreditkarte, wenn die Summe stimmt.

## Amazon Visa

Das Plugin ruft Stand und Umsätze der Amazon Visa ab. Herausgeber ist Openbank (Santander), die App heißt Openbank Pay und hieß bis
Februar 2026 Zinia.

1. „Haushalt > Amazon Visa einrichten“ öffnen, E-Mail-Adresse und 4-stellige PIN von Openbank Pay eintragen.
2. „Anmelden und Karten suchen“ wählen. Das Plugin zeigt die Karten mit ihrem Stand.
3. Neues Konto anlegen oder ein vorhandenes auswählen, zum Beispiel ein Offline-Konto mit Umsätzen aus WISO. Dann „Speichern“.
4. Umsätze abrufen wie bei jedem anderen Konto.

- **Inoffiziell:** Die Bank bietet für andere Programme keine Schnittstelle an. Das Plugin nutzt dieselbe wie ihre Internetseite. Ändert
  die Bank etwas, kann der Abruf ausfallen.
- **PIN:** Jameica speichert sie nur auf Wunsch, verschlüsselt auf dem Rechner. Sonst fragt das Plugin bei jedem Abruf. Lehnt die Bank die
  Anmeldung ab, vergisst das Plugin die gespeicherte PIN, damit weitere Abrufe den Zugang nicht sperren.
- **SMS:** Umsätze, die älter als 90 Tage sind, gibt die Bank erst nach einem Code per SMS heraus. Vorgeschlagen wird deshalb ein
  späterer Beginn. Ein früherer lässt sich jederzeit eintragen, der nächste Abruf holt die älteren Umsätze nach.
- **Vorgemerkte Umsätze** kommen mit. Sie werden beim Buchen aktualisiert und verschwinden, wenn die Bank sie nicht bucht. Im Stand
  des Kontos sind sie nicht enthalten.
- Doppelte Umsätze verhindert die Nummer der Bank. Umsätze ohne Nummer, zum Beispiel aus WISO, gelten als dieselbe Zahlung, wenn der
  Betrag gleich ist und höchstens drei Tage dazwischenliegen.
- Die Bank nennt nur den heutigen Stand. Die Stände der einzelnen Umsätze im abgerufenen Zeitraum rechnet das Plugin daraus zurück.
- Bekommst du eine neue Karte mit anderen Endziffern, suche sie mit „Anmelden und Karten suchen“ und wähle sie beim selben Konto aus.

## Kartenabrechnungen zuordnen

Die Karte wird in einer Summe vom Girokonto abgebucht. „Haushalt > Kartenabrechnungen zuordnen“ findet die Kartenumsätze, aus denen
diese Abbuchung besteht. Danach zählt jeder Kartenumsatz mit seiner eigenen Kategorie, die Abbuchung und die Gutschrift auf der Karte
zählen nicht mehr mit.

1. Unter „Abgebucht von“ das Girokonto auswählen.
2. Die Vorschläge ansehen und „Alle eindeutigen zuordnen“ wählen. Ein Doppelklick zeigt die Kartenumsätze einer Abrechnung, dort
   bekommen sie ihre Kategorien.

- **Genaue Summe:** Zugeordnet wird nur, wenn die Kartenumsätze abzüglich Erstattungen auf den Cent so hoch sind wie die Abbuchung.
- **Zeitraum:** Die Bank nennt ihn nicht. Das Plugin sucht ihn so, dass die Abrechnungen nacheinander ohne Lücke aufgehen. Ist das nur bei
  einer einzigen Abrechnung möglich oder die Abbuchung schon aufgeteilt, steht „bitte ansehen“ dabei.
- **Automatisch:** Ist das Girokonto ausgewählt, ordnet das Plugin nach jedem Abruf zu, was eindeutig aufgeht. Das lässt sich abschalten.
- **Nicht zugeordnet:** Dort stehen Abbuchungen, deren Summe nicht passt. Bei den ältesten fehlen meist Kartenumsätze. Stelle dann unter
  „Amazon Visa einrichten“ ein früheres „Umsätze ab“ ein.
- **Von Hand:** In der Umsatzliste die Abbuchung und die Kartenumsätze markieren, rechte Maustaste, „Dieselbe Zahlung auf zwei Konten“.
- In der WISO-Ansicht steht bei der Abbuchung „Kartenabrechnung“, aufgeklappt zeigt sie ihre Umsätze. In Hibiscus behält sie eine schon
  vorhandene Kategorie und zählt in den Auswertungen von Hibiscus weiter mit. Abhilfe: diese Kategorie dort von den Auswertungen ausnehmen.

## Zählerstände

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

## Umsätze aus WISO Mein Geld übernehmen

1. Datenbank sichern und in Hibiscus die Umsätze aller Konten abrufen.
2. In WISO unter „Ansicht > Buchungsliste anpassen“ alle Spalten einblenden und den Filter zurücksetzen. Dann „Buchungen >
   Aktionen > Export > Excel/CSV-Datei“ wählen und die Frage nach den Splitbuchungen mit Ja beantworten.
3. In WISO auch den Kategorienbaum exportieren (Datei mit der Endung `.Tre`).
4. „Haushalt > Umsätze aus WISO“ öffnen, Konto, Datei und Kategorienbaum wählen und auf „Prüfen“ klicken. Dabei wird noch
   nichts geändert.
5. Das Ergebnis ansehen und „Übernehmen“ wählen. Es wird alles gespeichert oder nichts.

- Die Datei darf mehrere Konten enthalten. Dann wählst du zusätzlich das Konto in WISO aus.
- Nötig sind die Spalten BuchungID, Buchungsdatum, Wertstellung, Empfänger/Auftraggeber, Verwendungszweck, Kategorie,
  Kategorie (lang) und Betrag. Genutzt werden auch Stand, Kontoname, IBAN/KontoNr, BIC/BLZ, Buchungstext, Notiz, End to End ID,
  Kundenreferenz, Mandatsreferenz, Gläubiger ID, Abw. Empfänger und Abw. Auftraggeber.
- WISO trennt die Ebenen einer Kategorie mit „ - “, und manche Namen enthalten das selbst. Mit dem Kategorienbaum ist der Pfad
  eindeutig. Kommt so ein Name nicht vor oder gibt es die Kategorien schon in Hibiscus, geht es auch ohne.
- Auch die QIF-Datei lässt sich einlesen, für jedes Konto einzeln. Sie enthält weniger Angaben.
- In Hibiscus muss vorher nichts gelöscht werden. Eingefügt wird nur, was fehlt. Vorhandene Umsätze bleiben und bekommen die
  Kategorie aus WISO, wenn ihnen noch keine fest zugeordnet ist. Dieselbe Datei kann man gefahrlos noch einmal einlesen.
- Fehlende Buchungen der letzten 90 Tage vor dem letzten Abruf fügt das Plugin nicht ein, weil die Bank sie noch liefern kann.
  Hol sie dir von dort: beim Konto mit der rechten Maustaste „Erweitert > Saldo und Datum zurücksetzen“, dann neu abrufen.
  Liefert die Bank weniger, lässt sich der Tag unter „Fehlende einfügen bis“ ändern.
- Fehlende Kategorien legt das Plugin samt Oberkategorien an. Regeln aus WISO stehen nicht in der Datei.
- IBAN, BIC, Gläubiger-ID, Mandat und Referenz kommen in die passenden Felder von Hibiscus, auch wenn sie nur im Text stehen.
- Aufgeteilte Buchungen: Fehlt der Umsatz in Hibiscus, wird je Teil ein Umsatz mit einer Notiz eingefügt. Gibt es ihn schon, bleibt
  er unverändert und das Plugin speichert die Aufteilung dazu.
  Hat die Aufteilung nur einen Teil über den vollen Betrag, wird daraus eine Buchung mit der Kategorie des Teils.
- Den Kontostand rechnet das Plugin vom Stand der Bank rückwärts und vergleicht ihn mit der Spalte „Stand“ aus WISO.
- Passt der Stand der Bank irgendwo nicht, nennt das Plugin den Zeitraum und den Betrag. Darunter zeigt es die Buchungen der
  Tage davor und danach mit dem Stand der Bank, dem gerechneten Stand und dem Stand aus WISO. Buchungen mit genau diesem
  Betrag sind rot. „WISO minus Bank“ ist der Unterschied am Ende des Tages, „Buchung in WISO“ nennt die Zeile in der Datei.
- Buchungen aus WISO, die es nach dem Stand der Bank dort nicht gab, werden ausgelassen und angezeigt. Stimmen WISO und Bank
  danach aber überein, gehört die Buchung dazu und wird eingefügt.
- Hat ein Umsatz kurz nach der Stelle genau den abweichenden Betrag, hat die Bank ihn vermutlich in den Tagen davor schon
  eingerechnet. Ältere Kontostände rechnet das Plugin dann nur aus den Umsätzen.
- Ändert sich der Stand in WISO, ohne dass die Buchung dazu in der Datei steht, zeigt das Plugin die Buchungen
  um diese Lücke. Erklärt sie den Unterschied zur Bank, kommen die Kontostände davor aus WISO.
- Liegen Buchungsdatum und Wertstellung mehr als einen Monat auseinander, weist die Prüfung darauf hin. Meist ist es ein Tippfehler.
- In der QIF-Datei steht nur ein Datum. Es gilt dann für Buchungstag und Wertstellung.

## Zählerstände aus WISO Mein Geld übernehmen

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

## So wird der Verbrauch gerechnet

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
- Der XML-Export von Hibiscus enthält die Daten dieses Plugins nicht. Für die Zählerstände gibt es „Alle Stände als CSV speichern“.

## Selbst bauen

`./build.sh <Jameica-Verzeichnis> <Hibiscus-Plugin-Verzeichnis>` mit JDK 17 oder neuer.
