import java.time.LocalDate;
import java.util.*;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;

/** Dieselbe Zahlung bei PayPal und auf dem Girokonto. Alle Daten sind erfunden. */
public class VerbundTest
{
  static int n = 0;

  static void gleich(String was, Object soll, Object ist)
  {
    if (!Objects.equals(soll, ist))
      throw new AssertionError(was + ": " + ist + " statt " + soll);
    n++;
  }

  static Buchung b(int id, int konto, String tag, double betrag, String name, String zweck, String art)
  {
    Buchung b = new Buchung();
    b.id = id;
    b.kontoId = konto;
    b.datum = LocalDate.parse(tag);
    b.betrag = betrag;
    b.name = name;
    b.zweck = zweck;
    b.art = art;
    return b;
  }

  static String text(Verbund v)
  {
    StringBuilder s = new StringBuilder();
    for (Paar x : v.paare)
      s.append(x.abbuchung.id).append('=').append(x.zahlungen.get(0).id).append(x.einzahlung == null ? "" : "+" + x.einzahlung.id).append(x.sicher ? "" : "?").append(' ');
    return (s + "offen ") + v.offen.stream().map(y -> y.id).toList();
  }

  static String giro(String haendler)
  {
    return "1000000000001/PP.1234.PP/. " + haendler + ", Ihr Einkauf bei " + haendler + " EREF: 1000000000001 MREF: ABC";
  }

  public static void main(String[] args) throws Exception
  {
    String pp = "PayPal Europe S.a.r.l. et Cie S.C.A";
    Set<Integer> dienst = Set.of(2);
    List<Buchung> l = new ArrayList<>(List.of(
        b(1, 2, "2026-03-02", -15, "Gartenmarkt Muster", "Rosenschere", "Purchase"),
        b(2, 2, "2026-03-02", 15, "Bankkonto", "", "Transfer"),
        b(3, 2, "2026-03-02", 15, "Gartenmarkt Muster", "", "Erstattung"),
        b(4, 2, "2026-03-03", -15, "Buchladen Beispiel GmbH", "Roman, buch@laden.example", "Zahlung"),
        b(5, 1, "2026-03-05", -15, pp, giro("Buchladen"), "Basislastschrift"),
        b(6, 1, "2026-03-06", -15, pp, giro("Gartenmarkt").replace("Gartenmarkt", "Garten markt"), "Basislastschrift")));
    gleich("gleicher Betrag, Haendler entscheidet", "5=4 6=1+2 offen []", text(new Verbund(l, dienst, null, Set.of())));
    gleich("schon vergeben", "6=1+2 offen []", text(new Verbund(l, dienst, null, Set.of(4, 5))));
    l.add(b(7, 1, "2026-03-07", -15, "Gartenmarkt Muster", "Kasse", "Karte"));
    l.add(b(8, 1, "2026-03-30", -15, pp, giro("Gartenmarkt"), "Basislastschrift"));
    gleich("anderer Partner und zu spaet", "5=4 6=1+2 offen [8]", text(new Verbund(l, dienst, null, Set.of())));
    // Der Name hilft nicht weiter
    l = new ArrayList<>(List.of(b(1, 2, "2026-03-02", -9.99, "M. Muster Online Shop", "", "Zahlung"), b(2, 1, "2026-03-04", -9.99, pp, giro("Strickwaren"), "")));
    gleich("nur Betrag", "2=1? offen []", text(new Verbund(l, dienst, null, Set.of())));
    l.add(0, b(3, 2, "2026-03-01", -9.99, "Anders", "", "Zahlung"));
    gleich("nicht eindeutig", "offen [2]", text(new Verbund(l, dienst, null, Set.of())));
    // Die Bank schreibt Umlaute und "&" anders
    String[][] namen = { { "Grüne Öse GmbH", "Grune Ose" }, { "Grüne Öse GmbH", "Gruene Oese" }, { "Maß GmbH", "Mas" }, { "Q&amp;X GmbH", "Q+X" }, { "Q&X", "Q+X GmbH" }, { "Hüt &amp; Co", "Hut + Co" } };
    for (String[] x : namen)
      gleich(x[0] + " / " + x[1], "2=1 offen []", text(new Verbund(List.of(b(1, 2, "2026-03-02", -5, x[0], "", ""), b(2, 1, "2026-03-04", -5, pp, giro(x[1]), "")), dienst, null, Set.of())));
    // Geld an Freunde: die Abbuchung nennt niemanden
    String ohne = "1000000000001/PP.1234.PP/. , Ihr Einkauf bei EREF: 1000000000001 MREF: ABC";
    l = new ArrayList<>(List.of(b(1, 2, "2026-03-02", -25, "Erika Beispiel", "", "Zahlung"), b(2, 1, "2026-03-04", -25, pp, ohne, "")));
    gleich("ohne Haendler", "2=1 offen []", text(new Verbund(l, dienst, null, Set.of())));
    l.add(1, b(3, 2, "2026-03-03", -25, "Max Muster", "", "Zahlung"));
    l.add(b(4, 1, "2026-03-05", -25, pp, ohne, ""));
    l.add(b(5, 3, "2026-03-05", -25, pp, ohne, ""));
    gleich("mehrere ohne Haendler, nur ein Abbuchungskonto", "2=1? 4=3? offen []", text(new Verbund(l, dienst, 1, Set.of())));
    l = new ArrayList<>(List.of(b(1, 2, "2026-03-02", -25, "Laden Muster", "", "Purchase"), b(2, 2, "2026-03-03", -25, "Max Muster", "", "Zahlung"), b(3, 1, "2026-03-05", -25, pp, ohne, "")));
    Verbund v = new Verbund(l, dienst, null, Set.of());
    gleich("ohne Haendler ist es kein Einkauf", "3=2 offen []", text(v));
    Verbund.Anteil art = Verbund.arten(v.paare).get(0);
    gleich("Auswertung", "2026 Zahlung 1 0 1", art.jahr + " " + art.art + " " + art.alle + " " + art.haendler + " " + art.ohne);
    gleich("Klartext", "A&B \"C\" 'D'", de.stefaktiv.hibiscus.haushalt.rechnung.Zeichen.klartext("A&amp;B &quot;C&quot; &#39;D&#039;"));
    // Abo: dieselbe Zahlung jeden Monat
    l = List.of(b(1, 2, "2026-01-05", -4, "Musikdienst", "", ""), b(2, 1, "2026-01-08", -4, pp, giro("Musikdienst"), ""), b(3, 2, "2026-02-05", -4, "Musikdienst", "", ""), b(4, 1, "2026-02-09", -4, pp, giro("Musikdienst"), ""));
    gleich("Abo", "2=1 4=3 offen []", text(new Verbund(l, dienst, null, Set.of())));
    // Von Hand, auch eine Abbuchung fuer mehrere Zahlungen
    Paar x = Verbund.vonHand(List.of(b(1, 3, "2026-01-05", -4, "A", "", ""), b(2, 3, "2026-01-06", -6, "B", "", ""), b(3, 1, "2026-02-01", -10, "Karte", "", "")), dienst);
    gleich("Kreditkarte", "3 2", x.abbuchung.id + " " + x.zahlungen.size());
    try
    {
      Verbund.vonHand(List.of(b(1, 2, "2026-01-05", -4, "A", "", ""), b(3, 1, "2026-02-01", -10, "PayPal", "", "")), dienst);
      throw new AssertionError("Betrag");
    }
    catch (de.willuhn.util.ApplicationException e)
    {
      n++;
    }
    // Welche Seite zaehlt
    x.einzahlung = b(9, 3, "2026-02-01", 10, "", "", "");
    Map<Integer, Paar> m = Map.of(3, x);
    gleich("ohne Kategorie zaehlt die Abbuchung", Set.of(1, 2, 9), Verbund.still(m, Set.of()));
    gleich("Zahlungen mit Kategorie", Set.of(3, 9), Verbund.still(m, Set.of(1, 2)));
    gleich("nur eine mit Kategorie", Set.of(1, 2, 9), Verbund.still(m, Set.of(1)));
    gleich("beide mit Kategorie", Set.of(1, 2, 9), Verbund.still(m, Set.of(1, 2, 3)));
    System.out.println("VerbundTest: " + n + " Pruefungen bestanden");
  }
}
