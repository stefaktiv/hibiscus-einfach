import java.time.LocalDate;
import java.util.*;
import de.stefaktiv.hibiscus.haushalt.daten.*;
import de.stefaktiv.hibiscus.haushalt.rechnung.*;

public class RechnungTest
{
  static int n;
  static void gleich(String was, double soll, double ist)
  {
    n++;
    if (Math.abs(soll - ist) > 0.001) throw new AssertionError(was + ": soll " + soll + ", ist " + ist);
  }
  static void wahr(String was, boolean b) { n++; if (!b) throw new AssertionError(was); }
  static LocalDate d(String s) { return LocalDate.parse(s); }
  static Stand s(String t, double w) { return new Stand(d(t), w, false); }
  static Tarif t(String ab, double ap, double gp, double abschlag, double bw, double zz)
  {
    Tarif t = new Tarif(); t.ab = d(ab); t.arbeitspreis = ap; t.grundpreis = gp; t.abschlag = abschlag; t.brennwert = bw; t.zustandszahl = zz; return t;
  }

  /** Baut eine Excel-Datei wie im Export von WISO. Zahlen beginnen mit '=', leer = keine Zelle. */
  static byte[] excel(String... zeilen) throws Exception
  {
    StringBuilder x = new StringBuilder("\uFEFF<?xml version=\"1.0\" encoding=\"utf-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
    StringBuilder t = new StringBuilder("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
    int r = 0, n = 0;
    for (String z : zeilen)
    {
      x.append("<row r=\"").append(++r).append("\">");
      int sp = 0;
      for (String f : z.split("\\|"))
      {
        String ref = (char) ('A' + 2 * sp++) + "" + r;
        if (f.isEmpty()) x.append("<c r=\"" + ref + "\" s=\"1\"/>");
        else if (f.startsWith("=")) x.append("<c r=\"" + ref + "\"><v>" + f.substring(1) + "</v></c>");
        else { x.append("<c t=\"s\" r=\"" + ref + "\"><v>" + n++ + "</v></c>"); t.append("<si><t>" + f + "</t></si>"); }
      }
      x.append("</row>");
    }
    java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
    try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(o))
    {
      zip.putNextEntry(new java.util.zip.ZipEntry("xl/worksheets/sheet1.xml")); zip.write(x.append("</sheetData></worksheet>").toString().getBytes("UTF-8"));
      zip.putNextEntry(new java.util.zip.ZipEntry("xl/sharedStrings.xml")); zip.write(t.append("</sst>").toString().getBytes("UTF-8"));
    }
    return o.toByteArray();
  }
  static String tag(String d) { return "=" + (d(d).toEpochDay() - d("1899-12-30").toEpochDay()); }
  static final String P = "Datum|Preis Pro Jahr|Abschlag Pro Monat|Preis Pro Einheit|MwST|Faktor";
  static final String K = "Datum|Zaehlerstand|Verbrauch|Versorgerablese|Notiz|Kennzeichnung|Kennzeichnung (Text)";

  static void wiso() throws Exception
  {
    Wiso w = Wiso.lesen(excel("Wasserstr. 1 - Gas", "", "Grunddaten Wohnnebenkosten\n", P, tag("2024-01-01") + "|=120|=100|=0.08|=0|=10.5", "",
        "Verbrauchsdaten Wohnnebenkosten", K, tag("2024-01-01") + "|=1000|=1000|Nein", tag("2024-07-01") + "|=1500.125|=500.125|Ja|Notiz &amp; mehr",
        tag("2024-10-01") + "|=80|=90|Nein", tag("2024-12-31") + "|=200|=120|Nein"));
    wahr("WISO Name und Art", w.name.equals("Wasserstr. 1 - Gas") && w.art == Zaehlerart.GAS);
    wahr("WISO Notiz", w.staende.get(1).notiz.equals("Versorgerablesung; Notiz & mehr") && w.staende.get(0).notiz == null);
    // Verbrauch 90 bei Stand 80: Anfangsstand waere negativ, also Endstand ergaenzen
    wahr("WISO durch Null", w.wechsel == 1 && w.luecken == 0 && w.staende.size() == 5 && w.staende.get(3).wechsel);
    gleich("WISO Endstand", 1590.125, w.staende.get(2).stand);
    gleich("WISO Faktor", 10.5, w.tarife.get(0).brennwert * w.tarife.get(0).zustandszahl);
    gleich("WISO Jahr", 500.125 + 90 + 120, new Verbrauch(w.staende, w.tarife, w.art).jahre(1).get(0).verbrauch);

    w = Wiso.lesen(excel("Haus - Strom", P, tag("2024-01-01") + "|=0|=0|=0.3|=19|=2", K, tag("2024-01-01") + "|=5000|=5000|Nein",
        tag("2024-03-01") + "|=5100|=100|Nein", tag("2024-05-01") + "|=60|=60|Nein", tag("2024-07-01") + "|=0|=0|Nein|Tausch", tag("2024-08-01") + "|=10|=10|Nein"));
    wahr("WISO Tausch mit Anfangsstand", w.wechsel == 2 && w.staende.get(2).wechsel && w.staende.get(2).stand == 0 && w.staende.get(2).datum.equals(d("2024-03-01")));
    wahr("WISO Tausch ohne Verbrauch", w.luecken == 1 && w.staende.get(4).wechsel && "Tausch".equals(w.staende.get(4).notiz));
    wahr("WISO Steuer", w.steuer && Math.abs(w.tarife.get(0).arbeitspreis - 0.6) < 1e-9 && w.tarife.get(0).brennwert == 0);
    for (String[] x : new String[][] { { "Gasse 3 - Strom", "STROM" }, { "Haus - Strom Einspeisung", "EINSPEISUNG" }, { "Stromstr. 1 Gaszähler", "GAS" },
        { "Garage", "SONSTIGES" }, { "Gasthof Kaltwasser", "WASSER" }, { "Fernwärme", "WAERME" }, { "Haushaltsstrom", "STROM" } })
      wahr("WISO Art " + x[0], Wiso.lesen(excel(x[0], K, tag("2024-01-01") + "|=1|=1")).art.name().equals(x[1]));
    for (byte[] b : new byte[][] { excel("Irgendwas", "A|B"), "Datum;Stand".getBytes(), { 'P', 'K', 3, 4, 0, 0 }, excel("x", K, tag("2024-01-01") + "|abc|=1") })
      try { Wiso.lesen(b); throw new AssertionError("WISO Fehler"); } catch (de.willuhn.util.ApplicationException e) { n++; }
  }

  public static void main(String[] a) throws Exception
  {
    // gleichmaessige Verteilung ueber Monatsgrenzen
    Verbrauch v = new Verbrauch(List.of(s("2025-01-16", 100), s("2025-02-15", 400)), List.of(), Zaehlerart.STROM);
    gleich("Januar", 160, v.messen(d("2025-01-01"), d("2025-02-01")).verbrauch);
    gleich("Februar", 140, v.messen(d("2025-02-01"), d("2025-03-01")).verbrauch);
    wahr("ohne Preis keine Kosten", v.messen(d("2025-01-01"), d("2025-02-01")).kosten == null);
    wahr("Januar lueckenhaft", v.messen(d("2025-01-01"), d("2025-02-01")).lueckenhaft());

    // Zaehlerwechsel mit Endstand und Anfangsstand am selben Tag
    v = new Verbrauch(List.of(s("2025-01-01", 1000), s("2025-01-11", 1100), new Stand(d("2025-01-11"), 5, true), s("2025-01-21", 55)), List.of(), Zaehlerart.STROM);
    gleich("Wechsel", 150, v.messen(d("2025-01-01"), d("2025-01-21")).verbrauch);
    wahr("Wechsel ohne Luecke", !v.messen(d("2025-01-01"), d("2025-01-21")).lueckenhaft());
    // Wechsel ohne Endstand: Luecke statt falscher Zahl
    v = new Verbrauch(List.of(s("2025-01-01", 1000), new Stand(d("2025-01-11"), 5, true), s("2025-01-21", 55)), List.of(), Zaehlerart.STROM);
    gleich("Wechsel ohne Endstand", 50, v.messen(d("2025-01-01"), d("2025-01-21")).verbrauch);
    wahr("Luecke gemeldet", v.messen(d("2025-01-01"), d("2025-01-21")).lueckenhaft());

    // Preiswechsel und Grundpreis: 365 Tage je 10 kWh, ab 1.7. anderer Preis
    v = new Verbrauch(List.of(s("2025-01-01", 0), s("2026-01-01", 3650)),
        List.of(t("2025-01-01", 0.30, 120, 100, 0, 0), t("2025-07-01", 0.40, 120, 110, 0, 0)), Zaehlerart.STROM);
    Zeitraum z = v.jahre(1).get(0);
    gleich("Kosten Preiswechsel", 1810 * 0.30 + 1840 * 0.40 + 120, z.kosten);
    gleich("Abschlaege", 1260, v.abschlaege(z.von, z.bis));
    wahr("nichts geschaetzt", z.geschaetzt == 0);

    // Gas: 100 m3 * 10,5 * 0,95
    v = new Verbrauch(List.of(s("2025-01-01", 0), s("2025-02-01", 100)), List.of(t("2025-01-01", 0.1, 0, 0, 10.5, 0.95)), Zaehlerart.GAS);
    z = v.messen(d("2025-01-01"), d("2025-02-01"));
    gleich("Gas kWh", 997.5, z.kwh);
    gleich("Gas Kosten", 99.75, z.kosten);
    z = new Verbrauch(List.of(s("2025-01-01", 0), s("2025-02-01", 100)), List.of(t("2025-01-01", 0.1, 0, 0, 0, 0)), Zaehlerart.GAS).messen(d("2025-01-01"), d("2025-02-01"));
    wahr("Gas ohne Brennwert ohne Kosten", z.kwh == null && z.kosten == null && !z.preiseVollstaendig);

    // Hochrechnung mit Vorjahr: Winter 10/Tag, Rest 2/Tag, neues Jahr doppelt so hoch
    v = new Verbrauch(List.of(s("2025-01-01", 0), s("2025-04-01", 900), s("2026-01-01", 1450), s("2026-04-01", 3250)), List.of(), Zaehlerart.STROM);
    z = v.jahre(1).get(0);
    wahr("Vorjahr genutzt", z.vorjahr);
    gleich("Hochrechnung", 1800 + 550 * 2, z.verbrauch);
    // ohne Vorjahr gleichmaessig
    v = new Verbrauch(List.of(s("2025-01-01", 0), s("2025-04-01", 900)), List.of(), Zaehlerart.STROM);
    z = v.jahre(1).get(0);
    gleich("Hochrechnung gerade", 3650, z.verbrauch);
    wahr("ohne Vorjahr", !z.vorjahr);
    // zu wenig Tage
    z = new Verbrauch(List.of(s("2025-01-01", 0), s("2025-01-10", 90)), List.of(), Zaehlerart.STROM).jahre(1).get(0);
    wahr("keine Hochrechnung", z.geschaetzt == 0);
    // Schaltjahr
    v = new Verbrauch(List.of(s("2023-01-01", 0), s("2024-01-01", 365), s("2024-02-15", 410)), List.of(t("2023-01-01", 1, 366, 0, 0, 0)), Zaehlerart.STROM);
    z = v.jahre(1).get(0);
    gleich("Schaltjahr Tage", 366, z.tage + z.geschaetzt);
    gleich("Schaltjahr Kosten", 366 + 366, z.kosten);
    // Abrechnungsjahr ab Oktober, erste Ablesung mittendrin
    v = new Verbrauch(List.of(s("2024-12-01", 0), s("2025-12-01", 365)), List.of(), Zaehlerart.STROM);
    List<Zeitraum> j = v.jahre(10);
    wahr("Jahre", j.size() == 2 && j.get(1).von.equals(d("2024-12-01")) && j.get(1).bis.equals(d("2025-10-01")) && j.get(0).von.equals(d("2025-10-01")));
    wahr("leer", new Verbrauch(List.of(), List.of(), Zaehlerart.STROM).jahre(1).isEmpty());
    wahr("ein Stand", new Verbrauch(List.of(s("2025-01-01", 5)), List.of(), Zaehlerart.STROM).monate().isEmpty());

    // Pruefung
    List<Stand> l = List.of(s("2025-01-01", 100), s("2025-03-01", 300));
    wahr("ok", Verbrauch.pruefen(l, s("2025-02-01", 200)) == null);
    wahr("zu niedrig", Verbrauch.pruefen(l, s("2025-04-01", 200)) != null);
    wahr("zu hoch", Verbrauch.pruefen(l, s("2025-02-01", 400)) != null);
    wahr("doppelt", Verbrauch.pruefen(l, s("2025-01-01", 100)) != null);
    wahr("neuer Zaehler", Verbrauch.pruefen(l, new Stand(d("2025-04-01"), 0, true)) == null);
    wahr("Tippfehler", Verbrauch.auffaellig(l, s("2025-04-01", 4000)));
    wahr("kein Tippfehler", !Verbrauch.auffaellig(l, s("2025-04-01", 420)));

    // Monatsletzter gilt als Monatsende, ausser es gibt auch eine Ablesung am Ersten
    v = new Verbrauch(List.of(s("2024-12-31", 0), s("2025-12-31", 730), s("2026-01-31", 800), s("2026-02-01", 810)), List.of(), Zaehlerart.STROM);
    gleich("Jahr bis 31.12.", 730, v.messen(d("2025-01-01"), d("2026-01-01")).verbrauch);
    gleich("beide Tage", 80, v.messen(d("2026-01-01"), d("2026-02-01")).verbrauch);
    wahr("kein Fehlalarm am Ersten", !Verbrauch.auffaellig(List.of(s("2025-01-01", 0), s("2025-10-31", 3000)), s("2025-11-01", 3010)));
    // Einspeisung: Grundpreis mindert den Erloes
    v = new Verbrauch(List.of(s("2025-01-01", 0), s("2026-01-01", 1000)), List.of(t("2025-01-01", 0.08, 20, 0, 0, 0)), Zaehlerart.EINSPEISUNG);
    gleich("Einspeisung", 60, v.jahre(1).get(0).kosten);

    wiso();

    // Kontostand rueckwaerts, auch eine Bewegung nach dem letzten Tag
    wahr("Verlauf", "[1000, 700, 700, 900]".equals(java.util.Arrays.toString(Verlauf.tage(1500, java.util.Map.of(d("2026-01-02"), -300L, d("2026-01-04"), 200L, d("2026-01-06"), 600L), d("2026-01-01"), d("2026-01-04")))));
    wahr("Achse", "[0, 50000, 100000, 150000, 200000, 250000]".equals(Verlauf.achse(10000, 210000, 5).toString()));
    wahr("Achse unter null", "[-100000, 0, 100000, 200000]".equals(Verlauf.achse(-5000, 200000, 3).toString()));
    wahr("Achse leer", "[0, 20, 40, 60, 80, 100]".equals(Verlauf.achse(0, 0, 5).toString()));
    wahr("Vorjahr", Verlauf.Zeitraum.VORJAHR.von(d("2026-05-05")).equals(d("2025-01-01")) && Verlauf.Zeitraum.VORJAHR.bis(d("2026-05-05")).equals(d("2025-12-31")));

    // CSV
    Zaehler x = new Zaehler(); x.bezeichnung = "Strom; Haus"; x.id = 7;
    List<Stand> c = Csv.lesen("Datum;Zählerstand\n01.02.2025;12.345,6\n2025-03-01;12400", x);
    gleich("CSV Zahl", 12345.6, c.get(0).stand);
    wahr("CSV Datum", c.get(1).datum.equals(d("2025-03-01")) && c.get(0).zaehlerId == 7);
    gleich("CSV Tausenderpunkt", 12345, Csv.lesen("1.2.25;12.345", x).get(0).stand);
    gleich("CSV Punkt als Komma", 123.45, Csv.lesen("1.2.25;123.45", x).get(0).stand);
    Stand s = new Stand(d("2025-05-01"), 3.25, true); s.notiz = "neu \"A\"; geprüft";
    c = Csv.lesen(Csv.KOPF + "\n" + Csv.zeile(x, s) + "\n\"Wasser\";;;;01.01.2025;1;nein;", x);
    wahr("CSV hin und zurueck", c.size() == 1 && c.get(0).wechsel && c.get(0).stand == 3.25 && s.notiz.equals(c.get(0).notiz));
    try { Csv.lesen("Datum;Stand\nxx;1", x); throw new AssertionError("CSV Fehler"); } catch (de.willuhn.util.ApplicationException e) { n++; }
    System.out.println(n + " Pruefungen bestanden");
  }
}
