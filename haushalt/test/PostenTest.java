import java.time.LocalDate;
import java.util.*;
import de.stefaktiv.hibiscus.haushalt.daten.*;
import de.stefaktiv.hibiscus.haushalt.rechnung.*;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich.Status;

/** Prueft Erkennung und Zuordnung regelmaessiger Zahlungen. Alle Daten sind erfunden. */
public class PostenTest
{
  static int n, id;
  static final LocalDate HEUTE = LocalDate.of(2026, 6, 20);
  static void wahr(String was, boolean b) { n++; if (!b) throw new AssertionError(was); }
  static LocalDate d(String s) { return LocalDate.parse(s); }
  static Buchung b(String t, double betrag, String name, String zweck, String g, String m, String iban)
  {
    Buchung b = new Buchung(); b.id = ++id; b.kontoId = 1; b.datum = d(t); b.betrag = betrag; b.name = name; b.zweck = zweck; b.glaeubiger = g; b.mandat = m; b.iban = iban; return b;
  }
  static List<Buchung> reihe(String ab, int monate, int anzahl, double betrag, String name, String zweck, String g, String m)
  {
    List<Buchung> l = new ArrayList<>();
    for (int i = 0; i < anzahl; ++i) l.add(b(d(ab).plusMonths(i * monate).plusDays(i % 3).toString(), betrag, name, zweck, g, m, null));
    return l;
  }
  static List<Erkennung.Vorschlag> suchen(List<Buchung> l) { return Erkennung.suchen(l, Set.of("de99"), HEUTE); }
  static Posten p(int id, double betrag, int monate, String faellig, String name, String g, String m)
  {
    Posten p = new Posten(); p.id = id; p.betrag = betrag; p.monate = monate; p.faellig = d(faellig); p.name = name; p.glaeubiger = g; p.mandat = m; return p;
  }
  static Abgleich ab(List<Posten> p, List<Buchung> l, Map<Integer, Integer> hand) { return new Abgleich(p, l, hand, Map.of(1, HEUTE), HEUTE); }

  public static void main(String[] a)
  {
    // Erkennung
    List<Erkennung.Vorschlag> v = suchen(reihe("2025-09-02", 1, 10, -95, "Stadtwerke", "Abschlag", null, null));
    wahr("monatlich", v.size() == 1 && v.get(0).posten.monate == 1 && v.get(0).posten.betrag == -95 && !v.get(0).posten.streng);
    wahr("vierteljaehrlich", suchen(reihe("2025-09-02", 3, 4, -55.08, "Rundfunk", "", "DE1", "M1")).get(0).posten.monate == 3);
    wahr("jaehrlich", suchen(reihe("2025-03-02", 12, 2, -300, "Versicherung", "", "DE1", "M1")).get(0).posten.monate == 12);
    wahr("zwei Kaeufe im Jahresabstand mit anderem Betrag", suchen(List.of(b("2025-03-02", -30, "Laden", "", null, null, null), b("2026-03-03", -80, "Laden", "", null, null, null))).isEmpty());
    wahr("ausgelaufen", suchen(reihe("2025-01-02", 1, 6, -95, "Alt", "", null, null)).isEmpty());
    // Name wechselt, Glaeubiger bleibt
    List<Buchung> l = reihe("2025-09-02", 1, 5, -40, "Telefon GmbH", "", "DE7", "M"); l.addAll(reihe("2026-02-02", 1, 5, -42, "TELEFON Deutschland AG & Co. KG", "", "DE7", "M"));
    v = suchen(l);
    wahr("Name geaendert", v.size() == 1 && v.get(0).buchungen.size() == 10 && v.get(0).posten.betrag == -42);
    // zwei Vertraege beim selben Partner
    l = reihe("2025-09-02", 1, 10, -20, "Vers AG", "", "DE7", "A"); l.addAll(reihe("2025-09-02", 1, 10, -80, "Vers AG", "", "DE7", "B"));
    wahr("zwei Mandate", suchen(l).size() == 2);
    // neues Mandat loest altes ab
    l = reihe("2025-09-02", 1, 5, -20, "Vers AG", "", "DE7", "A"); l.addAll(reihe("2026-02-02", 1, 5, -20, "Vers AG", "", "DE7", "B"));
    wahr("Mandat erneuert", suchen(l).size() == 1);
    // Zahlungsdienst
    l = reihe("2025-09-05", 1, 10, -9.99, "PayPal Europe", "123 Musikdienst, Ihr Einkauf bei Musikdienst, 99", "LU1", "P");
    for (String t : new String[] { "2025-10-01", "2025-10-09", "2026-01-15", "2026-04-30" }) l.add(b(t, -33.3, "PayPal Europe", "Ihr Einkauf bei Schuhladen, 1", "LU1", "P", null));
    v = suchen(l);
    wahr("PayPal", v.size() == 1 && v.get(0).posten.suchtext.equals("Musikdienst") && v.get(0).posten.bezeichnung.equals("Musikdienst"));
    // Abo zwischen unregelmaessigen Kaeufen
    l = reihe("2025-09-05", 1, 10, -8.99, "Kaufhaus", "", "DE5", null);
    for (int i = 0; i < 25; ++i) l.add(b(d("2025-09-01").plusDays(i * 11).toString(), -10 - i * 3.7, "Kaufhaus", "", "DE5", null, null));
    v = suchen(l);
    wahr("Abo im Kaufhaus", v.size() == 1 && v.get(0).posten.betrag == -8.99 && v.get(0).posten.streng);
    // Wocheneinkauf und Umbuchung
    l = new ArrayList<>(); for (int i = 0; i < 40; ++i) l.add(b(d("2025-09-01").plusDays(i * 7).toString(), -50 - (i * 37 % 60), "Supermarkt", "", null, null, null));
    for (int i = 0; i < 9; ++i) l.add(b(d("2025-10-01").plusMonths(i).toString(), -100, "Eigenes Konto", "", null, null, "DE99"));
    wahr("Einkauf und Umbuchung", suchen(l).isEmpty());
    // Nachzahlung verfaelscht den Betrag nicht
    l = reihe("2025-09-02", 1, 10, -95, "Stadtwerke", "", "DE3", "M"); l.add(b("2026-06-15", -240, "Stadtwerke", "", "DE3", "M", null));
    v = suchen(l); wahr("Nachzahlung", v.size() == 1 && v.get(0).posten.betrag == -95);
    wahr("Gehalt", suchen(reihe("2025-09-28", 1, 9, 2500, "Arbeitgeber", "", null, null)).get(0).posten.betrag == 2500);

    // Zuordnung: Betrag und Datum weichen ab
    Posten p = p(1, -95, 1, "2026-01-02", "Stadtwerke Musterstadt GmbH", "DE3", "M");
    l = new ArrayList<>(List.of(b("2026-03-02", -95, "x", "", "DE3", "M", null), b("2026-04-14", -95, "x", "", "DE3", "M", null), b("2026-05-02", -95, "x", "", "DE3", "M", null), b("2026-06-03", -120, "x", "", "DE3", "N", null)));
    Abgleich.Ergebnis e = ab(List.of(p), l, Map.of()).ergebnis(p);
    wahr("alle zugeordnet", e.termine.size() == 4 && e.termine.stream().allMatch(t -> t.buchung != null) && e.weitere.isEmpty());
    wahr("Betrag geaendert", e.status == Status.BETRAG && e.naechste.equals(d("2026-07-02")));
    wahr("offen", e.offen(HEUTE, d("2026-08-31")) == -190);
    // Name abgeschnitten und anders geschrieben
    p = p(1, -95, 1, "2026-05-02", "Stadtwerke Musterstadt GmbH", null, null);
    wahr("Name kuerzer", ab(List.of(p), List.of(b("2026-06-03", -95, "STADTWERKE MUSTERST", "", null, null, null)), Map.of()).ergebnis(p).letzte != null);
    wahr("Name Umlaut", ab(List.of(p(1, -95, 1, "2026-05-02", "Müller Bäcker", null, null)), List.of(b("2026-06-03", -95, "Baecker MUELLER", "", null, null, null)), Map.of()).vergeben(l.get(0)) == false);
    p = p(1, -95, 1, "2026-05-02", "Deutsche Bahn", null, null);
    wahr("anderer Name", ab(List.of(p), List.of(b("2026-06-03", -95, "Deutsche Telekom", "", null, null, null)), Map.of()).ergebnis(p).letzte == null);
    // Nur Name, Betrag und Tag falsch
    p = p(1, -95, 1, "2026-05-02", "Stadtwerke", null, null);
    wahr("nur Name", ab(List.of(p), List.of(b("2026-06-16", -12, "Stadtwerke", "", null, null, null)), Map.of()).ergebnis(p).letzte == null);
    // Ausbleiben
    p = p(1, -95, 1, "2026-05-02", "Stadtwerke", null, null);
    l = List.of(b("2026-05-02", -95, "Stadtwerke", "", null, null, null));
    e = ab(List.of(p), l, Map.of()).ergebnis(p);
    wahr("ueberfaellig", e.status == Status.UEBERFAELLIG && e.fehltSeit.equals(d("2026-06-02")) && e.termine.size() == 2);
    wahr("Konto veraltet", new Abgleich(List.of(p), l, Map.of(), Map.of(1, d("2026-05-20")), HEUTE).ergebnis(p).status == Status.VERALTET);
    wahr("bleibt aus", new Abgleich(List.of(p), l, Map.of(), Map.of(1, d("2026-09-01")), d("2026-09-01")).ergebnis(p).status == Status.AUSGEBLIEBEN);
    p.ende = d("2026-05-31");
    e = ab(List.of(p), l, Map.of()).ergebnis(p);
    wahr("beendet", e.status == Status.BEENDET && e.naechste == null && e.offen(HEUTE, d("2026-12-31")) == 0);
    // zwei Posten beim selben Glaeubiger ohne Mandat
    Posten x = p(1, -20, 1, "2026-05-02", null, "DE7", null), y = p(2, -80, 1, "2026-05-02", null, "DE7", null);
    Buchung b1 = b("2026-06-02", -82, "V", "", "DE7", null, null), b2 = b("2026-06-02", -20, "V", "", "DE7", null, null);
    Abgleich z = ab(List.of(x, y), List.of(b1, b2), Map.of());
    wahr("beste Paarung", z.ergebnis(x).letzte == b2 && z.ergebnis(y).letzte == b1);
    z = ab(List.of(x, y), List.of(b1, b2), Map.of(b1.id, 1, b2.id, 0));
    wahr("von Hand", z.ergebnis(x).letzte == b1 && z.ergebnis(y).letzte == null && z.vergeben(b2));
    x.streng = true;
    wahr("streng", ab(List.of(x), List.of(b1), Map.of()).ergebnis(x).letzte == null);
    // Zusatzzahlung und Erstattung
    p = p(1, -95, 1, "2026-05-02", "S", "DE3", null);
    e = ab(List.of(p), List.of(b("2026-06-02", -95, "S", "", "DE3", null, null), b("2026-06-10", -240, "S", "", "DE3", null, null), b("2026-06-11", 30, "S", "", "DE3", null, null)), Map.of()).ergebnis(p);
    wahr("Zusatz", e.weitere.size() == 1 && e.letzte.betrag == -95 && e.status == Status.OK);
    // Monatsende: 31. wird zum 28. und wieder zum 31.
    p = p(1, -5, 1, "2026-01-31", "S", "DE3", null);
    e = ab(List.of(p), List.of(b("2026-01-31", -5, "", "", "DE3", null, null), b("2026-02-28", -5, "", "", "DE3", null, null), b("2026-03-31", -5, "", "", "DE3", null, null), b("2026-04-30", -5, "", "", "DE3", null, null), b("2026-06-01", -5, "", "", "DE3", null, null)), Map.of()).ergebnis(p);
    wahr("Monatsende", e.termine.size() == 5 && e.naechste.equals(d("2026-06-30")));
    // nur Suchtext
    p = p(1, -5, 1, "2026-06-01", null, null, null); p.suchtext = "Verein Beitrag";
    wahr("Suchtext", ab(List.of(p), List.of(b("2026-06-01", -5, "Irgendwer", "Ver ein-Bei\ntrag 2026", null, null, null)), Map.of()).ergebnis(p).letzte != null);
    // Aufteilung wiederholen: Sammelabbuchung einer Versicherung, dazu Einkaeufe im selben Laden
    List<Buchung> vs = List.of(b("2026-01-02", -90, "Versicherung Muster AG", "", "DE1G", "M1", ""), b("2026-02-02", -90, "VERSICHERUNG MUSTER", "", "DE1G", "M1", ""),
        b("2026-02-05", -30, "Markt Beispiel", "", "", "", ""), b("2026-02-09", -41, "Markt Beispiel", "", "", "", ""), b("2026-03-02", -95, "Versicherung Muster AG", "", "DE1G", "M1", ""),
        b("2026-03-03", -90, "Ganz anderer Laden", "", "", "", ""), b("2026-03-04", 90, "Versicherung Muster AG", "", "DE1G", "M1", ""));
    for (int k = 0; k < vs.size(); ++k)
      vs.get(k).id = 100 + k;
    List<de.stefaktiv.hibiscus.haushalt.rechnung.Wiederholung> wd = de.stefaktiv.hibiscus.haushalt.rechnung.Wiederholung.suchen(vs, java.util.Set.of(100, 102));
    wahr("Wiederholungen", "101 true, 104 false".equals(wd.stream().map(q -> q.umsatz.id + " " + q.gleicherBetrag()).collect(java.util.stream.Collectors.joining(", "))));
    wahr("Vorlage mit gleichem Betrag", 100 == de.stefaktiv.hibiscus.haushalt.rechnung.Wiederholung.vorlage(b("2026-04-02", -90, "Versicherung Muster", "", "", "", ""), List.of(vs.get(0), vs.get(4))).vorlage.id);
    // Regeln
    de.stefaktiv.hibiscus.haushalt.daten.Regel r1 = new de.stefaktiv.hibiscus.haushalt.daten.Regel(); r1.glaeubiger = "DE1G"; r1.mandat = "M1"; r1.ab = d("2026-02-01");
    r1.teile = new ArrayList<>(List.of(new de.stefaktiv.hibiscus.haushalt.daten.Teil(-6000, "1", null), new de.stefaktiv.hibiscus.haushalt.daten.Teil(-3000, "2", null)));
    de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk rw = new de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk(List.of(r1), vs, java.util.Set.of());
    wahr("Regel teilt auf", rw.aufteilen.size() == 1 && rw.aufteilen.containsKey(vs.get(1)) && rw.pruefen.size() == 2 && rw.pruefen.containsKey(vs.get(4)));
    wahr("gesperrt", new de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk(List.of(r1), vs, java.util.Set.of(101)).aufteilen.isEmpty());
    vs.get(1).ausTeil = true;
    wahr("Teil aus WISO", new de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk(List.of(r1), vs, java.util.Set.of()).aufteilen.isEmpty());
    vs.get(1).ausTeil = false;
    de.stefaktiv.hibiscus.haushalt.daten.Regel r2 = new de.stefaktiv.hibiscus.haushalt.daten.Regel(); r2.name = "versicherung muster"; r2.ab = d("2026-01-01");
    de.stefaktiv.hibiscus.haushalt.daten.Teil rt = new de.stefaktiv.hibiscus.haushalt.daten.Teil(0, "3", null); rt.rest = true;
    r2.teile = new ArrayList<>(List.of(new de.stefaktiv.hibiscus.haushalt.daten.Teil(-6000, "1", null), rt));
    rw = new de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk(List.of(r2, r1), vs, java.util.Set.of());
    wahr("Rest", rw.aufteilen.get(vs.get(4)).get(1).cent == -3500 && "2".equals(rw.aufteilen.get(vs.get(1)).get(1).kategorieId) && rw.aufteilen.size() == 3);
    wahr("Rest in Gegenrichtung", !rw.aufteilen.containsKey(vs.get(6)) && rw.pruefen.containsKey(vs.get(6)));
    de.stefaktiv.hibiscus.haushalt.daten.Regel r3 = new de.stefaktiv.hibiscus.haushalt.daten.Regel(); r3.name = "Versicherung"; r3.suchtext = ""; r3.ab = d("2026-01-01");
    de.stefaktiv.hibiscus.haushalt.daten.Teil mitte = new de.stefaktiv.hibiscus.haushalt.daten.Teil(0, "9", null); mitte.rest = true;
    r3.teile = List.of(new de.stefaktiv.hibiscus.haushalt.daten.Teil(-1000, "5", "Vertrag 1"), mitte, new de.stefaktiv.hibiscus.haushalt.daten.Teil(-2000, "5", "Vertrag 2"));
    wahr("Rest in der Mitte", "[-1000, -6000, -2000]".equals(de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk.teile(r3, vs.get(0)).stream().map(q -> q.cent).toList().toString()));
    wahr("feste Betraege zu hoch", de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk.teile(r3, b("2026-02-02", -25, "Versicherung", "", "", "", "")) == null);
    r3.teile = List.of(r3.teile.get(0), mitte);
    wahr("ohne Rest entfaellt der Teil", de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk.teile(r3, b("2026-02-02", -10, "Versicherung", "", "", "", "")).size() == 1);
    r2.kontoId = 77;
    wahr("anderes Konto", new de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk(List.of(r2), vs, java.util.Set.of()).aufteilen.isEmpty());
    r2.kontoId = null; r2.name = null; r2.suchtext = " ";
    wahr("ohne Merkmal nie", new de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk(List.of(r2), vs, java.util.Set.of()).pruefen.isEmpty());
    System.out.println(n + " Pruefungen fuer regelmaessige Zahlungen bestanden");
  }
}
