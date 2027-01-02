/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;

/** Sucht in den Buchungen nach regelmaessigen Zahlungen. */
public final class Erkennung
{
  private static final int[] MONATE = { 1, 2, 3, 6, 12 };
  /** Erlaubte Abweichung der Abstaende in Tagen, passend zu MONATE. */
  private static final int[] SPIEL = { 7, 10, 13, 20, 30 };
  /** Zahlungsdienste buchen fuer viele Haendler ab. */
  private static final Pattern DIENST = Pattern.compile("paypal|klarna|amazon pay|stripe|adyen|sumup|giropay");
  private static final Pattern HAENDLER = Pattern.compile("(?i)einkauf\\s+bei\\s+([^,/;]{2,40})");

  /** Ein Vorschlag mit den Buchungen, aus denen er entstand. */
  public static class Vorschlag
  {
    public final Posten posten;
    public final List<Buchung> buchungen;

    Vorschlag(Posten posten, List<Buchung> buchungen)
    {
      this.posten = posten;
      this.buchungen = buchungen;
    }
  }

  private final LocalDate stand;
  private final List<Vorschlag> vorschlaege = new ArrayList<>();

  private Erkennung(LocalDate stand)
  {
    this.stand = stand;
  }

  /**
   * @param buchungen noch nicht zugeordnete Buchungen.
   * @param eigene IBANs der eigenen Konten. Umbuchungen werden nicht vorgeschlagen.
   */
  public static List<Vorschlag> suchen(List<Buchung> buchungen, Set<String> eigene, LocalDate stand)
  {
    Erkennung e = new Erkennung(stand);
    List<Buchung> l = new ArrayList<>();
    for (Buchung b : buchungen)
      if (b.betrag != 0 && (b.iban == null || !eigene.contains(Partner.eng(b.iban))))
        l.add(b);
    l.sort(Comparator.comparing((Buchung b) -> b.datum).thenComparingInt(b -> b.id));
    for (List<Buchung> g : gruppen(l))
      e.gruppe(g);
    e.vorschlaege.sort(Comparator.comparingDouble((Vorschlag v) -> v.posten.jeMonat()));
    return e.vorschlaege;
  }

  /** Fasst Buchungen zusammen, die sich Glaeubiger-ID, IBAN oder Namen teilen. */
  private static Collection<List<Buchung>> gruppen(List<Buchung> l)
  {
    int[] eltern = new int[l.size()];
    Map<String, Integer> erste = new HashMap<>();
    for (int i = 0; i < l.size(); ++i)
    {
      eltern[i] = i;
      Buchung b = l.get(i);
      String vz = b.betrag < 0 ? "-" : "+";
      for (String s : new String[] { "g" + Partner.eng(b.glaeubiger), "i" + Partner.eng(b.iban), "n" + Partner.schluessel(b.name) })
      {
        if (s.length() < 2)
          continue;
        Integer j = erste.putIfAbsent(vz + s, i);
        if (j != null)
          eltern[wurzel(eltern, i)] = wurzel(eltern, j);
      }
    }
    Map<Integer, List<Buchung>> g = new LinkedHashMap<>();
    for (int i = 0; i < l.size(); ++i)
      g.computeIfAbsent(wurzel(eltern, i), x -> new ArrayList<>()).add(l.get(i));
    return g.values();
  }

  private static int wurzel(int[] e, int i)
  {
    while (e[i] != i)
    {
      e[i] = e[e[i]];
      i = e[i];
    }
    return i;
  }

  private void gruppe(List<Buchung> g)
  {
    if (g.size() < 2)
      return;
    boolean dienst = g.stream().anyMatch(b -> DIENST.matcher(Partner.norm(b.name)).find());
    if (dienst)
    {
      for (List<Buchung> h : teilen(g, b -> Partner.eng(haendler(b))).values())
        if (!annehmen(h, haendler(h.get(0)), false))
          betraege(h, haendler(h.get(0)));
      return;
    }
    // Mehrere Vertraege beim selben Partner zuerst am Mandat trennen
    Map<String, List<Buchung>> mandate = teilen(g, b -> Partner.eng(b.mandat));
    if (mandate.size() > 1 && nebeneinander(mandate.values()))
    {
      for (List<Buchung> h : mandate.values())
        if (!annehmen(h, null, false))
          betraege(h, null);
      return;
    }
    if (annehmen(g, null, false))
      return;
    Map<String, List<Buchung>> namen = teilen(g, b -> Partner.schluessel(b.name));
    for (List<Buchung> h : namen.values())
      if (namen.size() == 1 || !annehmen(h, null, false))
        betraege(h, null);
  }

  private static Map<String, List<Buchung>> teilen(List<Buchung> l, Function<Buchung, String> f)
  {
    Map<String, List<Buchung>> m = new LinkedHashMap<>();
    for (Buchung b : l)
      m.computeIfAbsent(f.apply(b), x -> new ArrayList<>()).add(b);
    return m;
  }

  /** false, wenn nur ein Mandat das andere abgeloest hat. */
  private static boolean nebeneinander(Collection<List<Buchung>> l)
  {
    List<List<Buchung>> s = new ArrayList<>(l);
    s.sort(Comparator.comparing((List<Buchung> x) -> x.get(0).datum));
    for (int i = 1; i < s.size(); ++i)
      if (!s.get(i).get(0).datum.isAfter(s.get(i - 1).get(s.get(i - 1).size() - 1).datum))
        return true;
    return false;
  }

  private static String haendler(Buchung b)
  {
    Matcher m = HAENDLER.matcher(b.zweck == null ? "" : b.zweck.replaceAll("\\s+", " "));
    return m.find() ? m.group(1).trim() : null;
  }

  /** Letzter Versuch: gleiche Betraege. Solche Vorschlaege gelten spaeter nur bei passendem Betrag. */
  private void betraege(List<Buchung> l, String haendler)
  {
    List<Buchung> s = new ArrayList<>(l);
    s.sort(Comparator.comparingDouble((Buchung b) -> Math.abs(b.betrag)));
    List<Buchung> g = new ArrayList<>();
    for (Buchung b : s)
    {
      if (!g.isEmpty() && Math.abs(b.betrag) > Math.abs(g.get(0).betrag) + 0.005)
      {
        betrag(g, haendler);
        g = new ArrayList<>();
      }
      g.add(b);
    }
    betrag(g, haendler);
  }

  private void betrag(List<Buchung> g, String haendler)
  {
    g.sort(Comparator.comparing((Buchung b) -> b.datum));
    annehmen(g, haendler, true);
  }

  private boolean annehmen(List<Buchung> alle, String haendler, boolean streng)
  {
    // Fuer den Rhythmus zaehlt die juengere Zeit
    List<Buchung> l = alle.subList(Math.max(0, alle.size() - 13), alle.size());
    int n = l.size() - 1;
    if (n < 1)
      return false;
    long[] abstand = new long[n];
    for (int i = 0; i < n; ++i)
      abstand[i] = Abgleich.tage(l.get(i).datum, l.get(i + 1).datum);
    long[] sortiert = abstand.clone();
    java.util.Arrays.sort(sortiert);
    double mitte = (sortiert[(n - 1) / 2] + sortiert[n / 2]) / 2.0;
    for (int i = 0; i < MONATE.length; ++i)
    {
      int m = MONATE[i];
      double soll = 30.44 * m;
      if (Math.abs(mitte - soll) > SPIEL[i])
        continue;
      int passt = 0;
      for (long a : abstand)
        if (Math.abs(a - soll) <= SPIEL[i])
          passt++;
      // Zwei Zahlungen genuegen nur bei jaehrlicher Zahlung mit aehnlichem Betrag
      if (n == 1 && (m != 12 || Math.abs(l.get(0).betrag / l.get(1).betrag - 1) > 0.25))
        return false;
      // Bei haeufigen Kaeufen treffen gleiche Betraege auch zufaellig im passenden Abstand zusammen
      if (streng && n < (m == 1 ? 4 : m < 6 ? 3 : 2))
        return false;
      if (passt < (streng ? 0.8 : 0.7) * n)
        return false;
      Buchung letzte = l.get(n);
      if (letzte.datum.plusMonths(m + 1).isBefore(stand))
        return false; // laeuft wohl nicht mehr
      vorschlaege.add(new Vorschlag(posten(l, m, haendler, streng), new ArrayList<>(alle)));
      return true;
    }
    return false;
  }

  private static Posten posten(List<Buchung> l, int monate, String haendler, boolean streng)
  {
    int n = l.size();
    double betrag = l.get(n - 1).betrag;
    if (n > 2 && monate <= 3 && Math.abs(betrag / l.get(n - 2).betrag - 1) > 0.01)
    {
      // Der letzte Betrag kann ein Ausreisser sein, z.B. eine Nachzahlung
      List<Double> d = new ArrayList<>();
      for (Buchung b : l.subList(n - 3, n))
        d.add(b.betrag);
      Collections.sort(d);
      betrag = d.get(1);
    }
    Buchung muster = l.get(n - 1);
    for (Buchung b : l)
      if (Math.abs(b.betrag / betrag - 1) < 0.01)
        muster = b;

    Posten p = new Posten();
    p.name = muster.name;
    p.bezeichnung = haendler != null ? haendler : muster.name == null || muster.name.isBlank() ? "Unbekannt" : muster.name.trim();
    p.bezeichnung = p.bezeichnung.substring(0, Math.min(100, p.bezeichnung.length()));
    p.betrag = betrag;
    p.monate = monate;
    p.faellig = muster.datum;
    p.iban = muster.iban;
    p.glaeubiger = muster.glaeubiger;
    p.mandat = haendler == null ? muster.mandat : null;
    p.suchtext = haendler;
    p.streng = streng;
    return p;
  }
}
