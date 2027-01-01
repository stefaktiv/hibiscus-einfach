/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;

/**
 * Vergleicht die Buchungen aus WISO mit den Umsaetzen in Hibiscus. Jeder Umsatz in Hibiscus passt
 * hoechstens zu einer Buchung, damit gleiche Zahlungen am selben Tag richtig gezaehlt werden.
 */
public final class WisoAbgleich
{
  /** In QIF steht nur ein Datum, die Bank kennt Buchungstag und Wertstellung. */
  private static final int TAGE = 5;

  public enum Status
  {
    NEU("wird eingefügt"), DA("schon vorhanden"), KATEGORIE("vorhanden und bekommt die Kategorie"), AUFTEILEN(
        "vorhanden und wird aufgeteilt"), UNSICHER("vermutlich vorhanden"), SPAETER(
        "wird nicht eingefügt");

    private final String text;

    Status(String text)
    {
      this.text = text;
    }

    @Override
    public String toString()
    {
      return text;
    }
  }

  public static class Eintrag
  {
    public final Qif.Satz satz;
    public Status status;
    /** Passender Umsatz in Hibiscus. */
    public Buchung umsatz;

    Eintrag(Qif.Satz satz)
    {
      this.satz = satz;
    }
  }

  /** Tag, an dem Kontostand und Umsaetze nicht zusammenpassen. */
  public static class Bruch
  {
    public final LocalDate datum;
    public final double differenz;

    Bruch(LocalDate datum, long cent)
    {
      this.datum = datum;
      this.differenz = cent / 100.0;
    }
  }

  public final List<Eintrag> eintraege = new ArrayList<>();
  public final List<Bruch> brueche = new ArrayList<>();
  /** Kontostand vor dem Tag der ersten Buchung aus WISO. */
  public double anfang;
  /** true, wenn der Kontostand der Bank bekannt ist. */
  public boolean geprueft;
  private final Map<LocalDate, Long> ende = new HashMap<>();
  private final List<Buchung> umsaetze;

  /**
   * @param saetze Buchungen aus WISO, die aelteste zuerst.
   * @param umsaetze alle gebuchten Umsaetze des Kontos, sortiert nach Datum und ID.
   * @param bis fehlende Buchungen nur bis zu diesem Tag einfuegen.
   * @param wisoAnfang Kontostand in Cent vor der ersten Buchung laut WISO oder null. Gilt nur, wenn die Bank keinen geliefert hat.
   */
  public WisoAbgleich(List<Qif.Satz> saetze, List<Buchung> umsaetze, LocalDate bis, Long wisoAnfang)
  {
    this.umsaetze = umsaetze;
    for (Qif.Satz s : saetze)
      eintraege.add(new Eintrag(s));
    zuordnen();
    for (Eintrag e : eintraege)
    {
      if (e.status == null)
        e.status = e.satz.datum.isAfter(bis) ? Status.SPAETER : Status.NEU;
      else if (e.status == Status.DA && e.umsatz != null && !e.umsatz.kategorieFest && e.satz.teile.isEmpty() && !e.satz.kategorie.isEmpty())
        e.status = Status.KATEGORIE;
      else if (e.status == Status.DA && e.umsatz != null && !e.umsatz.geteilt && !e.satz.teile.isEmpty())
        e.status = Status.AUFTEILEN;
    }
    kontostand(wisoAnfang);
  }

  public long anzahl(Status s)
  {
    return eintraege.stream().filter(e -> e.status == s).count();
  }

  // ---------------------------------------------------------------- Zuordnung

  private void zuordnen()
  {
    Map<Long, List<Buchung>> frei = new HashMap<>();
    for (Buchung b : umsaetze)
      frei.computeIfAbsent(cent(b.betrag), k -> new ArrayList<>()).add(b);
    // Vom sicheren zum unsicheren Treffer
    for (int stufe = 0; stufe < 4; ++stufe)
    {
      for (Eintrag e : eintraege)
      {
        if (e.status != null)
          continue;
        Buchung b = suchen(frei, e.satz, stufe);
        if (b != null)
        {
          frei.get(e.satz.cent).remove(b);
          e.umsatz = b;
          e.status = stufe == 3 ? Status.UNSICHER : Status.DA;
        }
      }
      // Aufgeteilte Buchungen aus einem frueheren Import
      if (stufe == 0)
        for (Eintrag e : eintraege)
          if (e.status == null && !e.satz.teile.isEmpty())
            teile(frei, e);
    }
  }

  private static void teile(Map<Long, List<Buchung>> frei, Eintrag e)
  {
    List<Buchung> gefunden = new ArrayList<>();
    for (Qif.Satz t : e.satz.teile)
    {
      Buchung b = suchen(frei, t, 0);
      if (b == null)
        break;
      frei.get(t.cent).remove(b);
      gefunden.add(b);
    }
    if (gefunden.size() == e.satz.teile.size())
      e.status = Status.DA;
    else
      for (Buchung b : gefunden)
        frei.get(cent(b.betrag)).add(b);
  }

  /** Stufe 0: Tag und Partner, 1: Tag, 2: wenige Tage und Partner, 3: wenige Tage. */
  private static Buchung suchen(Map<Long, List<Buchung>> frei, Qif.Satz s, int stufe)
  {
    Buchung bester = null;
    long abstand = Long.MAX_VALUE;
    for (Buchung b : frei.getOrDefault(s.cent, List.of()))
    {
      long tage = Math.min(tage(s.datum, b.datum), tage(s.valuta == null ? s.datum : s.valuta, b.valuta == null ? b.datum : b.valuta));
      if (s.valuta == null && b.valuta != null)
        tage = Math.min(tage, tage(s.datum, b.valuta));
      if (tage > (stufe < 2 ? 0 : TAGE) || tage >= abstand)
        continue;
      if (stufe % 2 == 0 && !partner(s, b))
        continue;
      bester = b;
      abstand = tage;
    }
    return bester;
  }

  private static boolean partner(Qif.Satz s, Buchung b)
  {
    if (Partner.gleich(s.referenz, b.referenz) || Partner.gleich(s.iban, b.iban) || Partner.namePasst(s.name, b.name))
      return true;
    String x = Partner.eng(s.zweck);
    String y = Partner.eng(b.zweck);
    return x.length() >= 8 && y.length() >= 8 && (x.contains(y) || y.contains(x));
  }

  private static long tage(LocalDate a, LocalDate b)
  {
    return Math.abs(ChronoUnit.DAYS.between(a, b));
  }

  static long cent(double d)
  {
    return Math.round(d * 100);
  }

  // ---------------------------------------------------------------- Kontostand

  /** Kontostand nach dem eingefuegten Umsatz. An gemischten Tagen gilt der Stand am Ende des Tages. */
  public double[] staende(Eintrag e)
  {
    return staende.get(e);
  }

  private final Map<Eintrag, double[]> staende = new HashMap<>();

  private void kontostand(Long wisoAnfang)
  {
    TreeMap<LocalDate, List<Buchung>> alt = new TreeMap<>();
    TreeMap<LocalDate, List<Eintrag>> neu = new TreeMap<>();
    Set<LocalDate> tage = new HashSet<>();
    // Ohne Kontostand der Bank steht in jedem Umsatz 0
    geprueft = umsaetze.stream().anyMatch(b -> cent(b.saldo) != 0);
    for (Buchung b : umsaetze)
      alt.computeIfAbsent(b.datum, k -> new ArrayList<>()).add(b);
    for (Eintrag e : eintraege)
      if (e.status == Status.NEU)
        neu.computeIfAbsent(e.satz.datum, k -> new ArrayList<>()).add(e);
    tage.addAll(alt.keySet());
    tage.addAll(neu.keySet());
    if (tage.isEmpty())
      return;
    List<LocalDate> l = new ArrayList<>(tage);
    l.sort(null);
    long[] summe = new long[l.size()];
    Long[] bekannt = new Long[l.size()];
    int letzter = -1;
    for (int i = 0; i < l.size(); ++i)
    {
      for (Buchung b : alt.getOrDefault(l.get(i), List.of()))
        summe[i] += cent(b.betrag);
      for (Eintrag e : neu.getOrDefault(l.get(i), List.of()))
        summe[i] += e.satz.cent;
      if (geprueft && alt.containsKey(l.get(i)))
      {
        bekannt[i] = tagesende(alt.get(l.get(i)));
        letzter = i;
      }
    }
    // Rueckwaerts vom letzten bekannten Stand, danach vorwaerts
    long stand = letzter < 0 ? 0 : bekannt[letzter];
    for (int i = letzter; i >= 0; --i)
    {
      if (bekannt[i] != null)
      {
        if (bekannt[i] != stand)
          brueche.add(0, new Bruch(l.get(i + 1), stand - bekannt[i]));
        stand = bekannt[i];
      }
      ende.put(l.get(i), stand);
      stand -= summe[i];
    }
    long vorher = stand;
    stand = letzter < 0 ? 0 : bekannt[letzter];
    for (int i = letzter + 1; i < l.size(); ++i)
    {
      stand += summe[i];
      ende.put(l.get(i), stand);
    }
    // Stand vor dem ersten Tag aus WISO. In Hibiscus kann es noch aeltere Umsaetze geben.
    for (int i = 0; i < l.size() && l.get(i).isBefore(eintraege.get(0).satz.datum); ++i)
      vorher = ende.get(l.get(i));
    if (!geprueft && wisoAnfang != null)
    {
      long plus = wisoAnfang - vorher;
      ende.replaceAll((tag, x) -> x + plus);
      vorher = wisoAnfang;
    }
    anfang = vorher / 100.0;
    for (Map.Entry<LocalDate, List<Eintrag>> t : neu.entrySet())
    {
      long s = ende.get(t.getKey());
      boolean gemischt = alt.containsKey(t.getKey());
      if (!gemischt)
        for (Eintrag e : t.getValue())
          s -= e.satz.cent;
      for (Eintrag e : t.getValue())
      {
        List<Qif.Satz> teile = e.satz.einzeln();
        double[] d = new double[teile.size()];
        for (int i = 0; i < d.length; ++i)
        {
          if (!gemischt)
            s += teile.get(i).cent;
          d[i] = s / 100.0;
        }
        staende.put(e, d);
      }
    }
  }

  /** Manche Banken liefern die neueste Buchung des Tages zuerst. */
  private static long tagesende(List<Buchung> l)
  {
    int auf = 0, ab = 0;
    for (int i = 1; i < l.size(); ++i)
    {
      Buchung a = l.get(i - 1);
      Buchung b = l.get(i);
      if (cent(b.saldo) - cent(b.betrag) == cent(a.saldo))
        auf++;
      if (cent(a.saldo) - cent(a.betrag) == cent(b.saldo))
        ab++;
    }
    return cent(l.get(ab > auf ? 0 : l.size() - 1).saldo);
  }
}
