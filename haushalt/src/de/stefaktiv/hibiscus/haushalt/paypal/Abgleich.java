/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Vergleicht die Zahlungen von PayPal mit den Umsaetzen, die schon in Hibiscus stehen. */
public final class Abgleich
{
  /** Vorhandener Umsatz des Kontos. */
  public static class Umsatz
  {
    public final LocalDate datum;
    public final long cent;
    /** Transaktionscode oder null, zum Beispiel nach dem Einlesen aus WISO. */
    public final String code;

    public Umsatz(LocalDate datum, long cent, String code)
    {
      this.datum = datum;
      this.cent = cent;
      this.code = code;
    }
  }

  private Abgleich()
  {
  }

  public static LocalDate tag(Instant zeit)
  {
    return zeit.atZone(ZoneId.systemDefault()).toLocalDate();
  }

  /** Nur was den Stand in dieser Waehrung geaendert hat, das aelteste zuerst. Umrechnungen wissen danach, wofuer sie waren. */
  public static List<Nvp.Zahlung> gebucht(List<Nvp.Zahlung> alle, String waehrung)
  {
    List<Nvp.Zahlung> l = new ArrayList<>();
    for (Nvp.Zahlung z : alle)
      if (z.gebucht() && z.waehrung.equals(waehrung))
        l.add(z);
    l.sort(Comparator.comparing(z -> z.zeit));
    Set<Nvp.Zahlung> verwendet = new HashSet<>();
    for (Nvp.Zahlung z : l)
    {
      if (!z.typ.toLowerCase().startsWith("currency conversion"))
        continue;
      for (Nvp.Zahlung f : alle)
        if (f.gebucht() && !f.waehrung.equals(waehrung) && !f.typ.toLowerCase().startsWith("currency conversion") && !verwendet.contains(f)
            && Long.signum(f.cent) == Long.signum(z.cent) && Duration.between(f.zeit, z.zeit).abs().getSeconds() <= 5)
        {
          z.fremd = f;
          verwendet.add(f);
          break;
        }
    }
    return l;
  }

  /**
   * Die Zahlungen, die in Hibiscus noch fehlen. Es zaehlt der Transaktionscode. Umsaetze ohne Code gelten als dieselbe Zahlung, wenn der
   * Betrag gleich ist und hoechstens drei Tage dazwischenliegen.
   */
  public static List<Nvp.Zahlung> neue(List<Nvp.Zahlung> gebucht, List<Umsatz> vorhanden)
  {
    Set<String> codes = new HashSet<>();
    List<Umsatz> ohne = new ArrayList<>();
    for (Umsatz u : vorhanden)
      if (u.code == null || u.code.isBlank())
        ohne.add(u);
      else
        codes.add(u.code);
    List<Nvp.Zahlung> neu = new ArrayList<>();
    for (Nvp.Zahlung z : gebucht)
      if (!codes.contains(z.id))
        neu.add(z);
    // Erst die taggenauen Treffer, damit ein frueherer Umsatz keinem anderen die Zahlung wegnimmt
    for (int tage = 0; tage <= 3; tage++)
    {
      int grenze = tage;
      neu.removeIf(z -> {
        for (Umsatz u : ohne)
          if (u.cent == z.cent && Math.abs(ChronoUnit.DAYS.between(u.datum, tag(z.zeit))) == grenze)
            return ohne.remove(u);
        return false;
      });
    }
    return neu;
  }

  /** Stand nach jeder Zahlung, vom aktuellen Stand aus zurueckgerechnet. */
  public static long[] staende(List<Nvp.Zahlung> gebucht, long stand)
  {
    long[] l = new long[gebucht.size()];
    for (int i = l.length - 1; i >= 0; i--)
    {
      l[i] = stand;
      stand -= gebucht.get(i).cent;
    }
    return l;
  }
}
