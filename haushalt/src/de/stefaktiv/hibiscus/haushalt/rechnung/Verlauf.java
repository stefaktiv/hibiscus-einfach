/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Kontostand je Tag, vom heutigen Stand aus zurueckgerechnet. */
public final class Verlauf
{
  /** Auswahl fuer Listen und Verlaeufe. */
  public enum Zeitraum
  {
    TAGE30("Letzte 30 Tage"), MONATE3("Letzte 3 Monate"), MONATE12("Letzte 12 Monate"), JAHR("Laufendes Jahr"), VORJAHR("Letztes Jahr"),
    JAHRE5("Letzte 5 Jahre"), ALLES("Alles");

    public final String text;

    Zeitraum(String text)
    {
      this.text = text;
    }

    /** Erster Tag oder null bei ALLES. */
    public LocalDate von(LocalDate heute)
    {
      switch (this)
      {
        case TAGE30:
          return heute.minusDays(30);
        case MONATE3:
          return heute.minusMonths(3);
        case MONATE12:
          return heute.minusMonths(12);
        case JAHR:
          return heute.withDayOfYear(1);
        case VORJAHR:
          return heute.withDayOfYear(1).minusYears(1);
        case JAHRE5:
          return heute.minusYears(5);
        default:
          return null;
      }
    }

    /** Letzter Tag oder null, wenn es kein Ende gibt. */
    public LocalDate bis(LocalDate heute)
    {
      return this == VORJAHR ? heute.withDayOfYear(1).minusDays(1) : null;
    }

    public static Zeitraum von(String name)
    {
      for (Zeitraum z : values())
        if (z.name().equals(name))
          return z;
      return MONATE12;
    }
  }

  private Verlauf()
  {
  }

  /**
   * @param stand aktueller Stand in Cent
   * @param bewegungen Summe der Umsaetze je Tag in Cent, mindestens ab dem Tag nach von
   * @return Stand am Ende jedes Tages von "von" bis "bis"
   */
  public static long[] tage(long stand, Map<LocalDate, Long> bewegungen, LocalDate von, LocalDate bis)
  {
    long[] l = new long[(int) ChronoUnit.DAYS.between(von, bis) + 1];
    long s = stand;
    for (Map.Entry<LocalDate, Long> e : bewegungen.entrySet())
      if (e.getKey().isAfter(bis))
        s -= e.getValue();
    for (int i = l.length - 1; i >= 0; i--)
    {
      l[i] = s;
      s -= bewegungen.getOrDefault(von.plusDays(i), 0L);
    }
    return l;
  }

  /** Runde Werte fuer die Achse, der erste und der letzte schliessen alle Werte und die Null ein. */
  public static List<Long> achse(long min, long max, int schritte)
  {
    long unten = Math.min(0, min);
    long oben = Math.max(Math.max(0, max), unten + 100);
    double roh = (oben - unten) / (double) schritte;
    double zehner = Math.pow(10, Math.floor(Math.log10(roh)));
    long weite = (long) (zehner * 10);
    for (double d : new double[] { 1, 2, 2.5, 5 })
      if (zehner * d >= roh)
      {
        weite = Math.max(1, (long) (zehner * d));
        break;
      }
    List<Long> l = new ArrayList<>();
    for (long w = Math.floorDiv(unten, weite) * weite; ; w += weite)
    {
      l.add(w);
      if (w >= oben)
        return l;
    }
  }
}
