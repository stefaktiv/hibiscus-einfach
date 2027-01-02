/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;

/**
 * Ordnet Buchungen den regelmaessigen Zahlungen zu. Entscheidend ist der Zahlungspartner. Abweichungen bei
 * Betrag und Datum verhindern die Zuordnung nicht, sie werden nur gemeldet.
 */
public class Abgleich
{
  /** Zuordnung von Hand: gehoert zu keiner regelmaessigen Zahlung. */
  public static final int KEINE = 0;

  public enum Status
  {
    OK(""), BETRAG("Betrag geändert"), UEBERFAELLIG("überfällig"), AUSGEBLIEBEN("bleibt aus"), VERALTET("Konto nicht aktuell"),
    OHNE("noch keine Zahlung"), BEENDET("beendet");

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

  /** Eine Faelligkeit mit der zugeordneten Buchung oder null. */
  public static class Termin
  {
    public final LocalDate faellig;
    public Buchung buchung;

    Termin(LocalDate faellig)
    {
      this.faellig = faellig;
    }
  }

  /** Alles zu einer regelmaessigen Zahlung. */
  public static class Ergebnis
  {
    public final Posten posten;
    /** Termine von der ersten Zahlung bis zum naechsten offenen Termin, aelteste zuerst. */
    public final List<Termin> termine = new ArrayList<>();
    /** Weitere Buchungen desselben Partners, z.B. Nachzahlungen. */
    public final List<Buchung> weitere = new ArrayList<>();
    public Buchung letzte;
    /** Naechster offener Termin oder null. */
    public LocalDate naechste;
    /** Seit wann eine Zahlung fehlt oder null. */
    public LocalDate fehltSeit;
    public Status status = Status.OK;

    Ergebnis(Posten p)
    {
      this.posten = p;
    }

    /** Erwartete, noch nicht gebuchte Betraege mit Faelligkeit bis zu diesem Tag (einschliesslich). */
    public double offen(LocalDate heute, LocalDate bis)
    {
      if (status == Status.BEENDET || status == Status.AUSGEBLIEBEN)
        return 0;
      double summe = 0;
      for (LocalDate d = naechste; d != null && !d.isAfter(bis); d = nach(d))
        if (posten.ende == null || !d.isAfter(posten.ende))
          summe += posten.betrag;
      return summe;
    }

    private LocalDate nach(LocalDate d)
    {
      return posten.termin(index(posten, d) + 1);
    }
  }

  private static class Paar
  {
    Posten p;
    int k;
    Buchung b;
    int treffer;
    double kosten;
  }

  private final Map<Integer, Ergebnis> ergebnisse = new HashMap<>();
  private final Set<Integer> vergeben = new HashSet<>();

  /**
   * @param vonHand Umsatz-ID und Posten-ID der Zuordnungen von Hand, 0 = keine.
   * @param stand je Konto-ID der Tag, bis zu dem die Umsaetze bekannt sind.
   */
  public Abgleich(List<Posten> posten, List<Buchung> buchungen, Map<Integer, Integer> vonHand, Map<Integer, LocalDate> stand, LocalDate heute)
  {
    Map<Integer, Map<Integer, Buchung>> belegt = new HashMap<>();
    Map<Integer, Posten> nachId = new HashMap<>();
    Set<String> mandate = new HashSet<>();
    for (Posten p : posten)
    {
      nachId.put(p.id, p);
      belegt.put(p.id, new TreeMap<>());
      ergebnisse.put(p.id, new Ergebnis(p));
      if (!Partner.eng(p.mandat).isEmpty())
        mandate.add(mandat(p.glaeubiger, p.mandat));
    }

    List<Paar> paare = new ArrayList<>();
    for (Buchung b : buchungen)
    {
      Integer fest = vonHand.get(b.id);
      if (fest != null && fest == KEINE)
      {
        vergeben.add(b.id);
        continue;
      }
      if (fest != null && nachId.containsKey(fest))
      {
        paare.add(paar(nachId.get(fest), b, 100));
        continue;
      }
      for (Posten p : posten)
      {
        int t = Partner.treffer(p, b);
        if (t == 0 || (p.ende != null && b.datum.isAfter(p.ende.plusDays(p.toleranzTage))))
          continue;
        // Das Mandat gehoert ausdruecklich zu einem anderen Posten
        if (t < 4 && !Partner.eng(b.mandat).isEmpty() && mandate.contains(mandat(b.glaeubiger, b.mandat)))
          continue;
        Paar x = paar(p, b, t);
        boolean betrag = betragPasst(p, b.betrag);
        if (p.streng && !betrag)
          continue;
        // Nur am Namen erkannt: Betrag oder Termin muss passen
        if (t == 1 && !betrag && Math.abs(tage(p.termin(x.k), b.datum)) > p.toleranzTage)
          continue;
        paare.add(x);
      }
    }
    paare.sort(Comparator.comparingInt((Paar x) -> -x.treffer).thenComparingDouble(x -> x.kosten).thenComparing(x -> x.b.datum).thenComparingInt(x -> x.b.id));
    for (Paar x : paare)
    {
      Map<Integer, Buchung> t = belegt.get(x.p.id);
      if (!vergeben.contains(x.b.id) && !t.containsKey(x.k))
      {
        t.put(x.k, x.b);
        vergeben.add(x.b.id);
      }
    }
    // Rest: zusaetzliche Zahlungen beim besten Posten
    for (Paar x : paare)
      if (vergeben.add(x.b.id))
        ergebnisse.get(x.p.id).weitere.add(x.b);

    for (Posten p : posten)
      auswerten(ergebnisse.get(p.id), belegt.get(p.id), stand, heute);
  }

  private static String mandat(String glaeubiger, String mandat)
  {
    return Partner.eng(glaeubiger) + "/" + Partner.eng(mandat);
  }

  private static Paar paar(Posten p, Buchung b, int treffer)
  {
    Paar x = new Paar();
    x.p = p;
    x.b = b;
    x.k = index(p, b.datum);
    x.treffer = treffer;
    double rel = p.betrag == 0 ? 1 : Math.min(1, Math.abs(b.betrag - p.betrag) / Math.abs(p.betrag));
    x.kosten = rel * 30 + Math.abs(tage(p.termin(x.k), b.datum));
    return x;
  }

  /** Nummer des naechstgelegenen Termins. */
  static int index(Posten p, LocalDate d)
  {
    int k = (int) Math.round(tage(p.faellig, d) / (30.44 * p.monate));
    int best = k;
    for (int i = k - 1; i <= k + 1; ++i)
      if (Math.abs(tage(p.termin(i), d)) < Math.abs(tage(p.termin(best), d)))
        best = i;
    return best;
  }

  static long tage(LocalDate a, LocalDate b)
  {
    return ChronoUnit.DAYS.between(a, b);
  }

  public static boolean betragPasst(Posten p, double betrag)
  {
    return Math.abs(betrag - p.betrag) <= Math.abs(p.betrag) * p.toleranzProzent / 100 + 0.005;
  }

  private static void auswerten(Ergebnis e, Map<Integer, Buchung> belegt, Map<Integer, LocalDate> stand, LocalDate heute)
  {
    Posten p = e.posten;
    e.weitere.sort(Comparator.comparing((Buchung b) -> b.datum));
    List<Integer> k = new ArrayList<>(belegt.keySet());
    Collections.sort(k);
    // Ohne Zahlung beginnt die Reihe beim gespeicherten Termin
    int erster = k.isEmpty() ? 0 : k.get(0);
    int naechster = k.isEmpty() ? 0 : k.get(k.size() - 1) + 1;
    for (int i = erster; i < naechster; ++i)
    {
      Termin t = new Termin(p.termin(i));
      t.buchung = belegt.get(i);
      e.termine.add(t);
      if (t.buchung != null)
        e.letzte = t.buchung;
    }
    LocalDate offen = p.termin(naechster);
    if (p.beendet(heute) || (p.ende != null && offen.isAfter(p.ende)))
    {
      e.status = Status.BEENDET;
      return;
    }
    e.naechste = offen;
    if (e.letzte == null)
    {
      e.status = offen.plusDays(p.toleranzTage).isBefore(heute) ? Status.UEBERFAELLIG : Status.OHNE;
      if (e.status == Status.UEBERFAELLIG)
        e.fehltSeit = offen;
      return;
    }
    int fehlen = 0;
    for (LocalDate d = offen; d.plusDays(p.toleranzTage).isBefore(heute); d = p.termin(naechster + fehlen))
      fehlen++;
    if (fehlen > 0)
    {
      e.fehltSeit = offen;
      LocalDate s = stand.get(e.letzte.kontoId);
      boolean bekannt = s == null || !s.isBefore(offen.plusDays(p.toleranzTage));
      // Nach drei verpassten Terminen, bei seltenen Zahlungen nach zwei, ist sie wohl beendet
      e.status = !bekannt ? Status.VERALTET : fehlen >= (p.monate <= 3 ? 3 : 2) ? Status.AUSGEBLIEBEN : Status.UEBERFAELLIG;
      for (int i = 0; i < fehlen && bekannt; ++i)
        e.termine.add(new Termin(p.termin(naechster + i)));
    }
    else if (!betragPasst(p, e.letzte.betrag))
      e.status = Status.BETRAG;
  }

  public Ergebnis ergebnis(Posten p)
  {
    return ergebnisse.get(p.id);
  }

  /** true, wenn die Buchung zu einer regelmaessigen Zahlung gehoert oder bewusst zu keiner. */
  public boolean vergeben(Buchung b)
  {
    return vergeben.contains(b.id);
  }
}
