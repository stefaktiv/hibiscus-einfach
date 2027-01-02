import java.time.LocalDate;
import java.util.*;
import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.rechnung.*;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoAbgleich.Status;

/** Prueft das Lesen der QIF-Datei und den Abgleich. Alle Daten sind erfunden. */
public class WisoTest
{
  static int n, id;
  static void gleich(String was, Object soll, Object ist) { n++; if (!Objects.equals(soll, ist)) throw new AssertionError(was + ": " + ist + " statt " + soll); }
  static LocalDate d(String s) { return LocalDate.parse(s); }
  static Buchung b(String t, double betrag, String name, double saldo)
  {
    Buchung b = new Buchung(); b.id = ++id; b.datum = b.valuta = d(t); b.betrag = betrag; b.name = name; b.zweck = ""; b.saldo = saldo; return b;
  }
  static String q(String t, String betrag, String name) { return "D" + t + "\r\nT" + betrag + "\r\nP" + name + "\r\nNKeine Angabe\r\nMText\r\nLHaus:Strom\r\n^\r\n"; }
  static void fehler(String was, String text, String teil) { try { Qif.lesen(text); } catch (de.willuhn.util.ApplicationException e) { n++; if (e.getMessage().contains(teil)) return; throw new AssertionError(was + ": " + e.getMessage()); } throw new AssertionError(was); }

  static final String KOPF = "Wertstellung;Empfänger/Auftraggeber;Verwendungszweck;Kategorie;Betrag;Stand;Kontoname;BIC/BLZ;BuchungID;Buchungsdatum;Notiz;IBAN/KontoNr;Mandatsreferenz;End to End ID;Buchungstext;Kategorie (lang)\n";
  static String x(String wert, String buch, String name, String kat, String betrag, String stand, String konto, String nr, String lang)
  {
    return String.join(";", wert, name, "\"Text; mit Zeichen EREF: E9 IBAN: DE89370400440532013000\"", kat, betrag, stand, konto, "COBADEFFXXX", nr, buch, "", "DE89370400440532013000", "M1", "NOTPROVIDED", "Lastschrift", lang) + "\n";
  }
  static WisoListe.Konto eins(String zeilen, Pfade p) throws Exception { return WisoListe.lesen((KOPF + zeilen).getBytes("windows-1252"), p).values().iterator().next(); }
  static void listeFehler(String was, String text, String teil) { try { WisoListe.lesen(text.getBytes(), new Pfade(List.of())); } catch (de.willuhn.util.ApplicationException e) { n++; if (e.getMessage().contains(teil)) return; throw new AssertionError(was + ": " + e.getMessage()); } throw new AssertionError(was); }

  static void liste() throws Exception
  {
    Pfade leer = new Pfade(List.of());
    // Kategorienbaum und Pfade mit Trennzeichen im Namen
    List<List<String>> baum = Pfade.baum("Baumdaten\r\n\t0\r\n\tKopie\r\nAuto\r\n\tBenzin - Diesel\r\nNeben - Gewerbe\r\n\tServer\r\n\t\tMiete - Monat\r\nHaus\r\n");
    gleich("Baum", "[[Auto], [Auto, Benzin - Diesel], [Neben - Gewerbe], [Neben - Gewerbe, Server], [Neben - Gewerbe, Server, Miete - Monat], [Haus]]", baum.toString());
    String zeilen = x("30.12.2026", "29.12.2026", "A", "Miete - Monat", "-1.120,20", "41.882,09", "Giro", "9", "Neben - Gewerbe - Server - Miete - Monat")
        + x("28.12.2026", "28.12.2026", "B", "Benzin - Diesel", "-10,00", "43.002,29", "Giro", "8", "Auto - Benzin - Diesel") + x("27.12.2026", "27.12.2026", "C", "Keine", "5,00", "43.012,29", "Giro", "7", "Keine");
    WisoListe.Konto k = eins(zeilen, new Pfade(baum));
    gleich("Pfade", "[[], [Auto, Benzin - Diesel], [Neben - Gewerbe, Server, Miete - Monat]]", List.of(k.saetze.get(0).kategorie, k.saetze.get(1).kategorie, k.saetze.get(2).kategorie).toString());
    Qif.Satz s = k.saetze.get(2);
    gleich("Felder", "2026-12-29 2026-12-30 -112020 Text; mit Zeichen DE89370400440532013000 COBADEFFXXX M1 E9 Lastschrift null", s.datum + " " + s.valuta + " " + s.cent + " " + s.zweck + " " + s.iban + " " + s.bic + " " + s.mandat + " " + s.referenz + " " + s.art + " " + s.notiz);
    gleich("Anfang laut WISO", 4300729L, k.anfang);
    gleich("Stand passt", false, k.standPasstNicht);
    try { eins(zeilen, leer); throw new AssertionError("ohne Baum"); } catch (de.willuhn.util.ApplicationException e) { gleich("ohne Baum", true, e.getMessage().contains("„Neben - Gewerbe - Server - Miete - Monat“") && e.getMessage().startsWith("Bei 1 ")); }
    // Aufgeteilte Buchungen in den denkbaren Schreibweisen
    String vor = x("01.02.2020", "01.02.2020", "V", "Haus", "80,00", "80,00", "Giro", "1", "Haus");
    String nach = x("03.02.2020", "03.02.2020", "N", "Haus", "-1,00", "29,00", "Giro", "9", "Haus");
    String ganz = x("02.02.2020", "02.02.2020", "Markt", "Splitbuchung", "-50,00", "30,00", "Giro", "2", "Splitbuchung");
    for (String[] f : new String[][] { { "gleiche Nummer", ganz, "2", "2", "30,00" }, { "ohne Nummer", ganz, "", "", "" }, { "eigene Nummer", ganz, "3", "4", "" }, { "eigene Nummer, gleicher Stand", ganz, "3", "4", "30,00" }, { "nur Teile", "", "2", "2", "30,00" } })
    {
      k = eins(vor + f[1] + x("02.02.2020", "02.02.2020", "Markt", "Seife", "-20,00", f[4], "Giro", f[2], "Haus - Seife") + x("02.02.2020", "02.02.2020", "Markt", "Brot", "-30,00", f[4], "Giro", f[3], "Haus - Brot") + nach, leer);
      gleich(f[0], "3 -5000 [Haus, Seife] -2000 [Haus, Brot] -3000 0 false", k.saetze.size() + " " + k.saetze.get(1).cent + " " + k.saetze.get(1).teile.get(0).kategorie + " " + k.saetze.get(1).teile.get(0).cent + " " + k.saetze.get(1).teile.get(1).kategorie + " " + k.saetze.get(1).teile.get(1).cent + " " + k.anfang + " " + k.standPasstNicht);
    }
    // So schreibt es WISO: Teile ohne Stand, Text und IBAN, zwei Aufteilungen hintereinander, die neueste zuerst
    String t = "02.02.2020;Mieter;;%s;%s;;Giro;;%s;02.02.2020;;;;;;Haus - %s\n";
    String zwei = nach + x("02.02.2020", "02.02.2020", "Mieter", "Splitbuchung", "-50,00", "30,00", "Giro", "20", "Splitbuchung") + String.format(t, "Bad", "10,00", "31", "Bad") + String.format(t, "Hof", "-60,00", "30", "Hof")
        + x("02.02.2020", "02.02.2020", "Mieter", "Splitbuchung", "0,00", "80,00", "Giro", "19", "Splitbuchung") + String.format(t, "Bad", "10,00", "33", "Bad") + String.format(t, "Hof", "-10,00", "32", "Hof") + vor;
    k = eins(zwei, leer);
    gleich("zwei Aufteilungen", "4 2 2 0 false", k.saetze.size() + " " + k.saetze.get(1).teile.size() + " " + k.saetze.get(2).teile.size() + " " + k.anfang + " " + k.standPasstNicht);
    Qif.Satz g = k.saetze.get(2).teile.get(1);
    gleich("Teil erbt von der Gesamtbuchung", "-6000 [Haus, Hof] DE89370400440532013000 M1 Lastschrift Text; mit Zeichen", g.cent + " " + g.kategorie + " " + g.iban + " " + g.mandat + " " + g.art + " " + g.zweck);
    k = eins(zwei.replace("30,00;Giro;C", ";Giro;C").replace("80,00;Giro;C", ";Giro;C").replace("29,00;Giro;C", ";Giro;C"), leer);
    gleich("ohne Spalte Stand", "4 2 null false", k.saetze.size() + " " + k.saetze.get(2).teile.size() + " " + k.anfang + " " + k.standPasstNicht);
    listeFehler("Summe der Teile falsch", KOPF + zwei.replace("-60,00", "-61,00"), "aufgeteilte Buchung in Zeile 3 ist nicht vollständig");
    k = eins(vor + x("02.02.2020", "02.02.2020", "Markt", "Splitbuchung", "-50,00", "30,00", "Giro", "2", "Splitbuchung") + x("02.02.2020", "02.02.2020", "Markt", "Seife", "-20,00", "", "Giro", "3", "Haus - Seife") + x("02.02.2020", "02.02.2020", "Markt", "Brot", "-30,00", "", "Giro", "4", "Haus - Brot") + nach, leer);
    gleich("Teilnotiz", "Teil 1 von 2 einer aufgeteilten Buchung über -50,00 €", k.saetze.get(1).teile.get(0).notiz);
    // Eine Aufteilung mit nur einem Teil ueber den vollen Betrag ist eine Buchung, egal wie die Gesamtbuchung heisst
    for (String kat : new String[] { "Splitbuchung", "Keine", "Haus" })
    {
      k = eins(vor + x("02.02.2020", "02.02.2020", "Auto AG", kat, "-50,00", "30,00", "Giro", "2", kat) + "02.02.2020;Auto AG;;Kfz;-50,00;;Giro;;3;02.02.2020;;;;;;Haus - Kfz\n" + nach, leer);
      gleich("nur ein Teil, " + kat, "3 -5000 [Haus, Kfz] 0 0 0", k.saetze.size() + " " + k.saetze.get(1).cent + " " + k.saetze.get(1).kategorie + " " + k.saetze.get(1).teile.size() + " " + k.anfang + " " + k.spruenge.size());
    }
    // Zwei echte Buchungen ueber denselben Betrag bleiben zwei
    k = eins(vor + x("02.02.2020", "02.02.2020", "Auto AG", "Haus", "-25,00", "55,00", "Giro", "2", "Haus") + x("02.02.2020", "02.02.2020", "Auto AG", "Haus", "-25,00", "30,00", "Giro", "3", "Haus") + nach, leer);
    gleich("zwei gleiche Buchungen", "4 0", k.saetze.size() + " " + k.anfang);
    k = eins(vor + x("02.02.2020", "02.02.2020", "Auto AG", "Haus", "-25,00", "55,00", "Giro", "2", "Haus") + x("02.02.2020", "02.02.2020", "Andere AG", "Haus", "-25,00", "", "Giro", "3", "Haus"), leer);
    gleich("vorgemerkt mit gleichem Betrag", 3, k.saetze.size());
    listeFehler("Teile fehlen", KOPF + vor + ganz + nach, "aufgeteilte Buchung in Zeile 3");
    listeFehler("Nummer doppelt", KOPF + vor + nach + vor, "aufgeteilte Buchung");
    k = eins(vor + x("02.02.2020", "02.02.2020", "Q", "Haus", "-5,00", "99,00", "Giro", "5", "Haus"), leer);
    gleich("Stand passt nicht", "true null", k.standPasstNicht + " " + k.anfang);
    // Spalte Stand: anders sortierte Zeilen stoeren nicht, eine fehlende Buchung wird genannt
    StringBuilder zl = new StringBuilder();
    for (int i = 1; i <= 20; ++i)
      zl.append(x(String.format("%02d.03.2020", i), String.format("%02d.03.2020", i), "Z", "Haus", "1,00", (i == 5 ? 6 : i == 6 ? 5 : i > 12 ? i - 15 : i) + ",00", "Giro", "" + i, "Haus"));
    k = eins(zl.toString(), leer);
    gleich("Sprung", "0 false 1 2020-03-12 2020-03-13 -1500", k.anfang + " " + k.standPasstNicht + " " + k.spruenge.size() + " " + k.spruenge.get(0).von + " " + k.spruenge.get(0).bis + " " + k.spruenge.get(0).cent);
    // Die Luecke in der Datei erklaert den Unterschied zur Bank: davor gelten die Staende aus WISO
    WisoAbgleich w = new WisoAbgleich(k.saetze, List.of(b("2020-03-19", 1, "Z", 4), b("2020-03-20", 1, "Z", 5)), d("2026-01-01"), k.anfang);
    gleich("Stand vor der Luecke", "0.0 true 12.0 -2.0 0", w.anfang + " " + w.standAusWiso + " " + w.staende(w.eintraege.get(11))[0] + " " + w.staende(w.eintraege.get(12))[0] + " " + w.brueche.size());
    gleich("Umgebung der Luecke", "17 1200 -200", k.spruenge.get(0).umgebung.size() + " " + k.spruenge.get(0).umgebung.get(8).stand + " " + k.spruenge.get(0).umgebung.get(9).stand);
    // Nur WISO kennt die Gebuehr, liegt danach aber gleichauf mit der Bank: sie gehoert dazu
    String geb = x("10.02.2020", "10.02.2020", "A", "Haus", "50,00", "50,00", "Giro", "1", "Haus") + x("12.02.2020", "12.02.2020", "Gebuehr", "Haus", "-15,00", "35,00", "Giro", "2", "Haus")
        + x("13.02.2020", "13.02.2020", "B", "Haus", "5,00", "40,00", "Giro", "3", "Haus") + x("14.02.2020", "14.02.2020", "C", "Haus", "1,00", "41,00", "Giro", "4", "Haus");
    for (int plus : new int[] { 0, 15 })
    {
      k = eins(geb, leer);
      w = new WisoAbgleich(k.saetze, List.of(b("2020-02-10", 50, "A", 35 + plus), b("2020-02-13", 5, "B", 40 + plus), b("2020-02-14", 1, "C", 41 + plus)), d("2026-01-01"), k.anfang);
      gleich("Gebuehr nur in WISO " + plus, plus == 0 ? "1 0 1 1 0.0" : "0 1 0 0 0.0", w.anzahl(Status.NEU) + " " + w.anzahl(Status.ZUVIEL) + " " + w.brueche.size() + " " + (w.brueche.isEmpty() ? 0 : w.brueche.get(0).nachgeholt.size()) + " " + w.anfang);
    }
    // Dieselbe Gebuehr steht an zwei Tagen in der Datei, die Bank hat sie einmal geliefert
    k = eins(geb.replace("5,00;40,00", "-15,00;20,00").replace("1,00;41,00", "1,00;21,00"), leer);
    w = new WisoAbgleich(k.saetze, List.of(b("2020-02-10", 50, "A", 35), b("2020-02-13", -15, "", 20), b("2020-02-14", 1, "C", 21)), d("2026-01-01"), k.anfang);
    WisoAbgleich.Bruch br = w.brueche.get(0);
    gleich("doppelt in WISO", "1 1 3 4", br.nachgeholt.size() + " " + br.doppelt.size() + " " + br.nachgeholt.iterator().next().satz.zeile + " " + br.doppelt.get(0).satz.zeile);
    gleich("WISO minus Bank", "[1500, null, 0, 0]", w.umgebung(br).stream().map(z -> "" + z.wisoMinusBank).toList().toString());
    gleich("zwei Konten", "[Giro, Spar]", WisoListe.lesen((KOPF + vor + vor.replace("Giro", "Spar")).getBytes(), leer).keySet().toString());
    listeFehler("Spalten", "Wertstellung;Betrag\n1.1.2020;5", "BuchungID, Buchungsdatum");
    listeFehler("falsche Datei", "Hallo", "keine Buchungsliste");
    listeFehler("Betrag", KOPF + vor.replace("80,00;80,00", "abc;80,00"), "Zeile 2 hat keinen lesbaren Betrag");
    // Kontostand aus WISO, wenn die Bank keinen geliefert hat, und Vergleich ueber die Wertstellung
    k = eins(vor + nach, leer);
    w = new WisoAbgleich(k.saetze, List.of(b("2019-01-01", 7, "Alt", 0)), d("2026-01-01"), 1000L);
    gleich("Anfang aus WISO", "10.0 90.0", w.anfang + " " + w.staende(w.eintraege.get(0))[0]);
    w = new WisoAbgleich(k.saetze, List.of(b("2019-01-01", 7, "Alt", 100), b("2020-02-01", 80, "V", 180)), d("2026-01-01"), 1000L);
    gleich("Bank geht vor", 100.0, w.anfang);
  }

  public static void main(String[] a) throws Exception
  {
    String iban = "DE89370400440532013000"; // Beispiel-IBAN aus der Norm
    List<Qif.Satz> l = Qif.lesen("!Type:Bank\r\nD30.12.2026\r\nT-1.736,22\r\nPKartenfirma\r\nNKeine Angabe\r\nMRechnung 12 EREF: abc MREF: IPG:77:X CRED: DE98ZZZ09999999999 IBAN: " + iban
        + " BIC: COBADEFFXXX ABWA: Anderer Name\r\nLGeld:Karte:Privat\r\n^\r\nD30.12.2026\r\nT12,00\r\nPErster\r\nNLastschrift\r\nMIBAN: DE00123 bleibt\r\nLSteuer / Rest\r\n^\r\n"
        + "D1.2.2020\r\nT-50,00\r\nPMarkt\r\nMEinkauf\r\nLEssen\r\nSEssen\r\nEBrot\r\n$-30,00\r\nSHaus:Putzen\r\n$-15,00\r\n^\r\n");
    gleich("Anzahl", 3, l.size());
    Qif.Satz s = l.get(2);
    gleich("Reihenfolge am selben Tag", "Erster", l.get(1).name);
    gleich("Tausenderpunkt", -173622L, s.cent);
    gleich("Pfad", List.of("Geld", "Karte", "Privat"), s.kategorie);
    gleich("Felder", "abc|IPG:77:X|DE98ZZZ09999999999|" + iban + "|COBADEFFXXX|Anderer Name|Rechnung 12|null", s.referenz + "|" + s.mandat + "|" + s.glaeubiger + "|" + s.iban + "|" + s.bic + "|" + s.name2 + "|" + s.zweck + "|" + s.art);
    gleich("falsche IBAN bleibt im Text", "IBAN: DE00123 bleibt", l.get(1).zweck);
    gleich("Art", "Lastschrift", l.get(1).art);
    gleich("Schraegstrich", List.of("Steuer / Rest"), l.get(1).kategorie);
    List<Qif.Satz> t = l.get(0).teile;
    gleich("Teile", 3, t.size());
    gleich("Teilbetraege", List.of(-3000L, -1500L, -500L), List.of(t.get(0).cent, t.get(1).cent, t.get(2).cent));
    gleich("Teiltext", "Brot Einkauf", t.get(0).zweck);
    gleich("Notiz", "Teil 2 von 3 einer aufgeteilten Buchung über -50,00 €", t.get(1).notiz);
    // Umgebrochener Text, dessen Zeilen wie Felder beginnen
    s = Qif.lesen("!Type:Bank\nD01.02.2020\nT-5,00\nPName\nMZeile eins\nDanke\nTeil\nSommer\nLA\n^\n").get(0);
    gleich("Umbruch", "Zeile eins Danke Teil Sommer", s.zweck);
    gleich("ohne Abschluss", 1, Qif.lesen("!Type:Bank\nD01.02.2020\nT-5,00\nPName").size());
    gleich("anderes Konto ist keine Kategorie", List.of(), Qif.lesen("!Type:Bank\nD01.02.2020\nT5,00\nL[Sparbuch]\n^").get(0).kategorie);
    gleich("Kategorienliste uebergehen", 1, Qif.lesen("!Type:Cat\nNAuto\nE\n^\n!Type:Bank\nD01.02.2020\nT5,00\n^").size());
    fehler("CSV", "Datum;Betrag\n1;2", "keine QIF");
    fehler("zwei Konten", "!Type:Bank\n^\n!Type:Bank\n^", "mehrere Konten");
    fehler("Datum", "!Type:Bank\nDxx\nT5,00\n^", "ab Zeile 2 hat kein lesbares Datum");

    // Abgleich: 3 gleiche Zahlungen in WISO, 2 in Hibiscus
    l = Qif.lesen("!Type:Bank\n" + q("10.03.2026", "-10,00", "Stadtwerke") + q("05.03.2026", "-5,00", "Kiosk") + q("05.03.2026", "-5,00", "Kiosk") + q("05.03.2026", "-5,00", "Kiosk")
        + q("02.03.2026", "-7,00", "Alt") + q("01.03.2026", "100,00", "Lohn"));
    List<Buchung> h = List.of(b("2026-03-05", -5, "KIOSK GmbH", 83), b("2026-03-05", -5, "KIOSK GmbH", 78), b("2026-03-12", -10, "Stadtwerke Musterstadt", 68));
    WisoAbgleich w = new WisoAbgleich(l, h, d("2026-03-31"), null);
    gleich("neu", 3L, w.anzahl(Status.NEU));
    gleich("Kategorie dazu", 3L, w.anzahl(Status.KATEGORIE));
    gleich("Anfang", 0.0, w.anfang);
    gleich("Stand", 93.0, w.staende(w.eintraege.get(1))[0]);
    gleich("gemischter Tag", 78.0, w.staende(w.eintraege.stream().filter(e -> e.status == Status.NEU && e.satz.cent == -500).findFirst().get())[0]);
    gleich("kein Bruch", 0, w.brueche.size());
    w = new WisoAbgleich(l, h, d("2026-03-04"), null);
    gleich("spaeter", 1L, w.anzahl(Status.SPAETER));
    // Unsicher: gleicher Betrag, anderer Name, zwei Tage Abstand
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("10.03.2026", "-10,00", "Stadtwerke")), List.of(b("2026-03-12", -10, "Tankstelle", 0)), d("2026-03-31"), null);
    gleich("unsicher", 1L, w.anzahl(Status.UNSICHER));
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("10.03.2026", "-10,00", "Stadtwerke")), List.of(b("2026-03-19", -10, "Stadtwerke", 0)), d("2026-03-31"), null);
    gleich("zu weit weg", 1L, w.anzahl(Status.NEU));
    // Bruch: In Hibiscus fehlen 20 Euro, die auch WISO nicht kennt. Zweiter Tag absteigend geliefert
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.01.2026", "1,00", "X")), List.of(b("2026-03-01", 1, "A", 100), b("2026-03-03", 2, "C", 85), b("2026-03-03", 3, "B", 83)), d("2026-03-31"), null);
    gleich("Bruch", "2026-03-03 -20.0", w.brueche.get(0).datum + " " + w.brueche.get(0).differenz);
    gleich("ein Bruch", 1, w.brueche.size());
    gleich("Zeitraum des Bruchs", "2026-03-01 0", w.brueche.get(0).davor + " " + w.brueche.get(0).neu.size());
    // Eine von Hand erfasste Buchung, die es bei der Bank nie gab, wird ausgelassen
    l = Qif.lesen("!Type:Bank\n" + q("02.03.2026", "-15,00", "Doppelt") + q("01.03.2026", "-4,00", "Frueher"));
    w = new WisoAbgleich(l, List.of(b("2026-03-01", 1, "A", 100), b("2026-03-03", 3, "B", 103)), d("2026-03-31"), null);
    gleich("nur in WISO", "1 1 0 103.0", w.anzahl(Status.ZUVIEL) + " " + w.anzahl(Status.NEU) + " " + w.brueche.size() + " " + w.anfang);
    // Der erste Tag der Bank ist unvollstaendig, die Gutschrift danach kennt nur WISO
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.03.2026", "15,00", "Spaeter am Tag")), List.of(b("2026-03-01", 1, "A", 100), b("2026-03-03", 3, "B", 118)), d("2026-03-31"), null);
    gleich("erster Tag", "1 0 99.0", w.anzahl(Status.NEU) + " " + w.brueche.size() + " " + w.anfang);
    // Die Bank hat eine Gebuehr schon im Stand des Vortags abgezogen: aeltere Staende rechnen ohne sie
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.01.2026", "1,00", "X")), List.of(b("2026-03-01", 1, "A", 85), b("2026-03-03", -15, "Gebuehr", 85), b("2026-03-03", 5, "B", 90)), d("2026-03-31"), null);
    gleich("vorgezogen", "1 Gebuehr 98.0", w.brueche.size() + " " + w.brueche.get(0).vorgezogen.name + " " + w.anfang);
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.01.2026", "1,00", "X")), List.of(b("2026-02-27", 1, "D", 99), b("2026-03-01", 1, "A", 85), b("2026-03-03", -15, "Gebuehr", 85), b("2026-03-03", 5, "B", 90)), d("2026-03-31"), null);
    gleich("vorgezogen, nicht am Rand", "1 Gebuehr 97.0", w.brueche.size() + " " + w.brueche.get(0).vorgezogen.name + " " + w.anfang);
    List<WisoAbgleich.Zeile> um = w.umgebung(w.brueche.get(0));
    gleich("Umgebung", "[9900/9900/false, 8500/10000/false, 8500/null/true, 9000/9000/false]", um.stream().map(z -> z.standBank + "/" + z.gerechnet + "/" + z.treffer).toList().toString());
    // Der Unterschied reicht bis zum aeltesten Umsatz der Bank. Dauert er laenger, fehlt eher etwas
    for (String[] f : new String[][] { { "2026-02-27", "true 97.0" }, { "2026-01-15", "false 82.0" } })
    {
      w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.01.2026", "1,00", "X")), List.of(b(f[0], 1, "D", 84), b("2026-03-01", 1, "A", 85), b("2026-03-03", -15, "Gebuehr", 85), b("2026-03-03", 5, "B", 90)), d("2026-03-31"), null);
      gleich("vorgezogen ab " + f[0], "1 " + f[1], w.brueche.size() + " " + (w.brueche.get(0).vorgezogen != null) + " " + w.anfang);
    }
    // Umsaetze eines Tages in beliebiger Reihenfolge
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.01.2026", "1,00", "X")), List.of(b("2026-03-01", 1, "A", 100), b("2026-03-03", -2, "C", 103), b("2026-03-03", 1, "D", 104), b("2026-03-03", 5, "B", 105)), d("2026-03-31"), null);
    gleich("gemischte Reihenfolge", 0, w.brueche.size());
    // Ohne Bankdaten ab null, aufgeteilte Buchung mit laufendem Stand, danach zweiter Import
    l = Qif.lesen("!Type:Bank\nD01.02.2020\nT-50,00\nPMarkt\nSEssen\n$-30,00\nSHaus\n$-20,00\n^\nD01.01.2020\nT80,00\nPAnfang\n^");
    w = new WisoAbgleich(l, List.of(), d("2026-01-01"), null);
    gleich("Staende der Teile", "[50.0, 30.0]", Arrays.toString(w.staende(w.eintraege.get(1))));
    w = new WisoAbgleich(l, List.of(b("2020-01-01", 80, "Anfang", 80), b("2020-02-01", -30, "Markt", 50), b("2020-02-01", -20, "Markt", 30)), d("2026-01-01"), null);
    gleich("zweiter Import", 2L, w.anzahl(Status.DA));
    // Die Bank hat die Buchung schon als einen Umsatz geliefert
    Buchung ganz = b("2020-02-01", -50, "Markt", 30);
    ganz.kategorieFest = true;
    w = new WisoAbgleich(l, List.of(b("2020-01-01", 80, "Anfang", 80), ganz), d("2026-01-01"), null);
    gleich("wird aufgeteilt", "1 0", w.anzahl(Status.AUFTEILEN) + " " + w.anzahl(Status.NEU));
    gleich("Notiz ohne Zusatz", null, l.get(1).teile.get(0).eigeneNotiz);
    ganz.geteilt = true;
    w = new WisoAbgleich(l, List.of(b("2020-01-01", 80, "Anfang", 80), ganz), d("2026-01-01"), null);
    gleich("schon aufgeteilt", 2L, w.anzahl(Status.DA));
    // PayPal: Gebuehr getrennt, Ausgleichsbuchung, Stand nur von heute
    gleich("Code", "9AB12345678901234", WisoAbgleich.code("max@example.orgCompleted9AB12345678901234Gebühren"));
    gleich("Code vor Temporary", "7XY12345Z67890123", WisoAbgleich.code("Removed7XY12345Z67890123Temporary Hold"));
    gleich("kein Code", null, WisoAbgleich.code("DE12345678901234567890 ABCDEFGHIJKLMNOPQ"));
    l = Qif.lesen("!Type:Bank\n" + q("01.01.2024", "100,00", "Alt") + q("17.01.2024", "-0,80", "Max") + q("17.01.2024", "20,00", "Max") + q("05.02.2024", "-6,50", "Ausgleich") + q("06.02.2024", "-5,00", "Laden"));
    for (Qif.Satz x : l)
    {
      if (x.name.equals("Max")) x.code = "9AB12345678901234";
      if (x.name.equals("Ausgleich")) { x.name = ""; x.zweck = "Automatische Ausgleichsbuchung"; }
    }
    Buchung netto = b("2024-01-17", 19.2, "Max", 999), laden = b("2024-02-06", -5, "Laden", 777), anders = b("2024-02-04", -6.5, "Echte Zahlung", 5);
    netto.code = "9AB12345678901234"; laden.code = "1AB12345678901234"; anders.code = "2AB12345678901234";
    w = new WisoAbgleich(l, List.of(netto, laden), d("2024-02-06"), 0L, 10770L);
    gleich("PayPal", "1 2 2 0 0.0 0", w.anzahl(Status.DA) + " " + w.anzahl(Status.KATEGORIE) + " " + w.anzahl(Status.NEU) + " " + w.brueche.size() + " " + w.anfang + " " + w.nurHibiscus().size());
    gleich("PayPal Stand", "[112.7]", Arrays.toString(w.staende(w.eintraege.stream().filter(e -> WisoAbgleich.ausgleich(e.satz)).findFirst().get())));
    w = new WisoAbgleich(l, List.of(netto, anders, laden), d("2024-02-06"), 0L, 10770L);
    gleich("Ausgleich ist eine echte Zahlung", "1 1 0.0", w.anzahl(Status.UNSICHER) + " " + w.anzahl(Status.NEU) + " " + w.anfang);
    // Tippfehler im Buchungsdatum
    l = Qif.lesen("!Type:Bank\n" + q("30.12.2024", "1,00", "X") + "\n" + q("31.12.2024", "2,00", "Y"));
    for (Qif.Satz x : l) x.valuta = d(x.cent == 100 ? "2023-12-30" : "2025-01-02");
    gleich("Daten weit auseinander", "[100]", new WisoAbgleich(l, List.of(), d("2026-01-01"), null).weitAuseinander().stream().map(x -> x.cent).toList().toString());
    liste();
    // Tempo
    StringBuilder sb = new StringBuilder("!Type:Bank\n");
    List<Buchung> viele = new ArrayList<>();
    for (int i = 0; i < 20000; ++i) { LocalDate x = d("2005-01-01").plusDays(i / 3); sb.append(q(x.getDayOfMonth() + "." + x.getMonthValue() + "." + x.getYear(), "-" + (i % 50) + ",00", "Laden " + i % 7)); if (i > 10000) viele.add(b(x.toString(), -(i % 50), "Laden " + i % 7, 1)); }
    long z = System.nanoTime();
    w = new WisoAbgleich(Qif.lesen(sb.toString()), viele, d("2030-01-01"), null);
    gleich("viele", 10001L, w.anzahl(Status.NEU));
    System.out.println("WisoTest: " + n + " Pruefungen bestanden, 20.000 Buchungen in " + (System.nanoTime() - z) / 1000000 + " ms");
  }
}
