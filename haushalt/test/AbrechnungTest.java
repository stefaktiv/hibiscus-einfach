import java.time.LocalDate;
import java.util.*;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.rechnung.Kartenabrechnung;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;

/** Kreditkartenabrechnungen und ihre Umsaetze. Alle Daten sind erfunden. */
public class AbrechnungTest
{
  static int n = 0;
  static int id = 0;
  static final int GIRO = 1;
  static final int KARTE = 2;
  static final String BANK = "Openbank Muster";

  static void gleich(String was, Object soll, Object ist)
  {
    if (!Objects.equals(soll, ist))
      throw new AssertionError(was + ": " + ist + " statt " + soll);
    n++;
  }

  static Buchung b(int konto, LocalDate tag, LocalDate valuta, long cent, String name)
  {
    Buchung b = new Buchung();
    b.id = ++id;
    b.kontoId = konto;
    b.datum = tag;
    b.valuta = valuta;
    b.betrag = cent / 100.0;
    b.name = name;
    b.zweck = "";
    return b;
  }

  /** Alle Umsaetze und je Abbuchung die IDs, die dazugehoeren. */
  static class Fall
  {
    List<Buchung> alle = new ArrayList<>();
    Map<Integer, Set<Integer>> soll = new TreeMap<>();
    List<Buchung> abbuchungen = new ArrayList<>();
    List<Buchung> gutschriften = new ArrayList<>();
  }

  /** Abgerechnet wird jeweils am 20., abgebucht am 2. des Folgemonats. Zufaellige Kaeufe, auch Erstattungen. */
  static Fall fall(int monate, long zufall, boolean gutschrift, String bank)
  {
    Random r = new Random(zufall);
    Fall f = new Fall();
    List<Buchung> kauf = new ArrayList<>();
    LocalDate start = LocalDate.of(2026, 1, 21);
    for (LocalDate t = start; t.isBefore(start.plusMonths(monate)); t = t.plusDays(1))
      for (int i = r.nextInt(3); i > 0; i--)
        kauf.add(b(KARTE, t.minusDays(r.nextInt(3)), t, r.nextInt(12) == 0 ? 500 + r.nextInt(3000) : -(200 + r.nextInt(9000)), "Laden " + i));
    f.alle.addAll(kauf);
    for (int m = 0; m < monate; m++)
    {
      LocalDate von = start.plusMonths(m);
      LocalDate bis = von.plusMonths(1);
      Set<Integer> ids = new TreeSet<>();
      long summe = 0;
      for (Buchung x : kauf)
        if (!x.valuta.isBefore(von) && x.valuta.isBefore(bis))
        {
          ids.add(x.id);
          summe += Math.round(x.betrag * 100);
        }
      LocalDate ab = bis.withDayOfMonth(2).plusMonths(1);
      Buchung g = b(GIRO, ab, ab, summe, bank);
      f.abbuchungen.add(g);
      f.alle.add(g);
      f.soll.put(g.id, ids);
      if (gutschrift)
        f.gutschriften.add(b(KARTE, ab.plusDays(1), ab.plusDays(1), -summe, ""));
    }
    f.alle.addAll(f.gutschriften);
    f.alle.sort(Comparator.comparing(x -> x.datum));
    return f;
  }

  static Kartenabrechnung rechnen(List<Buchung> l)
  {
    return new Kartenabrechnung(l, KARTE, GIRO, Set.of(), Map.of(), Set.of("7"), Set.of());
  }

  static Map<Integer, Set<Integer>> ids(Kartenabrechnung a)
  {
    Map<Integer, Set<Integer>> m = new TreeMap<>();
    for (Paar x : a.paare)
    {
      Set<Integer> l = new TreeSet<>();
      x.zahlungen.forEach(b -> l.add(b.id));
      m.put(x.abbuchung.id, l);
    }
    return m;
  }

  static boolean genau(Kartenabrechnung a)
  {
    return a.paare.stream().allMatch(x -> x.zahlungen.stream().mapToLong(b -> Math.round(b.betrag * 100)).sum() == Math.round(x.abbuchung.betrag * 100));
  }

  public static void main(String[] args) throws Exception
  {
    int falsch = 0;
    int sicher = 0;
    for (int z = 0; z < 60; z++)
    {
      Fall f = fall(6, z, z % 2 == 0, BANK);
      Kartenabrechnung a = rechnen(f.alle);
      gleich("vollstaendig " + z, f.soll, ids(a));
      gleich("Gutschriften " + z, z % 2 == 0 ? 6L : 0L, a.paare.stream().filter(x -> x.einzahlung != null).count());
      // Der Abruf faengt mitten in einem Zeitraum an
      List<Buchung> l = new ArrayList<>(f.alle);
      l.removeIf(x -> x.datum.isBefore(LocalDate.of(2026, 3, 9)));
      a = rechnen(l);
      if (!genau(a))
        throw new AssertionError("Summe");
      for (Paar x : a.paare)
        if (x.sicher)
        {
          sicher++;
          Set<Integer> s = new TreeSet<>();
          x.zahlungen.forEach(b -> s.add(b.id));
          if (!s.equals(f.soll.get(x.abbuchung.id)))
            falsch++;
        }
    }
    gleich("angeschnittener Zeitraum: nichts Falsches als eindeutig", 0, falsch);
    gleich("die vier vollstaendigen Abrechnungen", 240, sicher);

    // Eine Buchung rutscht in die naechste Abrechnung
    Fall f = fall(6, 5, true, BANK);
    Buchung g3 = f.abbuchungen.get(2);
    Buchung g4 = f.abbuchungen.get(3);
    Buchung rand = f.alle.stream().filter(x -> f.soll.get(g3.id).contains(x.id)).max(Comparator.comparing(x -> x.valuta)).get();
    g3.betrag -= rand.betrag;
    g4.betrag += rand.betrag;
    f.gutschriften.get(2).betrag = -g3.betrag;
    f.gutschriften.get(3).betrag = -g4.betrag;
    f.soll.get(g3.id).remove(rand.id);
    f.soll.get(g4.id).add(rand.id);
    gleich("Buchung am Rand", f.soll, ids(rechnen(f.alle)));

    // Ein Cent Unterschied reicht, damit nichts zugeordnet wird
    Fall c = fall(4, 9, true, BANK);
    c.abbuchungen.get(1).betrag -= 0.01;
    Kartenabrechnung a = rechnen(c.alle);
    gleich("ein Cent daneben", List.of(c.abbuchungen.get(1).id), a.offen.stream().map(x -> x.abbuchung.id).toList());
    gleich("danach geht es weiter", 3, a.paare.size());

    // Andere Abbuchungen stoeren nicht, und die Bank ist auch ohne bekannten Namen zu erkennen
    Fall d = fall(5, 11, true, "Bank XY");
    d.alle.add(b(GIRO, LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 1), -25000, "Autokredit"));
    d.alle.sort(Comparator.comparing(x -> x.datum));
    gleich("Bank an den Gutschriften erkannt", d.soll, ids(rechnen(d.alle)));
    Fall e = fall(5, 12, false, "Bank XY");
    gleich("ohne Hinweis nichts", 0, rechnen(e.alle).paare.size());
    e.abbuchungen.forEach(x -> x.kategorieId = "7");
    gleich("an der Kategorie erkannt", e.soll, ids(rechnen(e.alle)));

    // Schon verknuepft: nur die spaetere Gutschrift kommt dazu
    Fall h = fall(3, 13, true, BANK);
    Map<Integer, Paar> da = new HashMap<>();
    Set<Integer> erledigt = new HashSet<>();
    for (Paar x : rechnen(h.alle).paare)
    {
      if (da.size() == 2)
        x.einzahlung = null;
      else
        erledigt.add(x.einzahlung.id);
      da.put(x.abbuchung.id, x);
      erledigt.add(x.abbuchung.id);
      x.zahlungen.forEach(b -> erledigt.add(b.id));
    }
    a = new Kartenabrechnung(h.alle, KARTE, GIRO, erledigt, da, Set.of(), Set.of());
    gleich("Gutschrift nachgetragen", "1 " + h.gutschriften.get(2).id, a.paare.size() + " " + a.paare.get(0).einzahlung.id);
    a = new Kartenabrechnung(h.alle, KARTE, GIRO, Set.of(), Map.of(), Set.of(), Set.of(h.abbuchungen.get(0).id));
    gleich("schon aufgeteilt", "false true", a.paare.get(0).sicher + " " + a.paare.get(1).sicher);

    List<Buchung> hand = new ArrayList<>(List.of(b(KARTE, LocalDate.of(2026, 1, 5), null, -400, "A"), b(KARTE, LocalDate.of(2026, 1, 6), null, 100, "B"),
        b(GIRO, LocalDate.of(2026, 2, 1), null, -300, BANK), b(KARTE, LocalDate.of(2026, 2, 1), null, 300, "")));
    Paar x = Kartenabrechnung.vonHand(hand, Set.of(KARTE));
    gleich("von Hand", "2 " + hand.get(3).id, x.zahlungen.size() + " " + x.einzahlung.id);
    gleich("es zaehlen die Umsaetze", Set.of(hand.get(2).id, hand.get(3).id), Kartenabrechnung.still(Map.of(1, x)));
    hand.get(0).betrag = -4.01;
    try
    {
      Kartenabrechnung.vonHand(hand, Set.of(KARTE));
      throw new AssertionError("falsche Summe angenommen");
    }
    catch (de.willuhn.util.ApplicationException y)
    {
      gleich("falsche Summe", true, y.getMessage().contains("genau so hoch"));
    }
    long t = System.nanoTime();
    Fall gross = fall(60, 1, true, BANK);
    gleich("fuenf Jahre", gross.soll, ids(rechnen(gross.alle)));
    System.out.println("AbrechnungTest: " + n + " Pruefungen bestanden, fuenf Jahre in " + (System.nanoTime() - t) / 1000000 + " ms");
  }
}
