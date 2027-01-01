/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;

/** Findet Umsaetze, die sich wie ein frueherer aufteilen lassen, zum Beispiel die Sammelabbuchung einer Versicherung. */
public final class Wiederholung
{
  public final Buchung umsatz;
  /** Der letzte aufgeteilte Umsatz davor. */
  public final Buchung vorlage;

  private Wiederholung(Buchung umsatz, Buchung vorlage)
  {
    this.umsatz = umsatz;
    this.vorlage = vorlage;
  }

  /** true, wenn die Betraege der Vorlage ohne Aenderung passen. */
  public boolean gleicherBetrag()
  {
    return WisoAbgleich.cent(umsatz.betrag) == WisoAbgleich.cent(vorlage.betrag);
  }

  /**
   * Vorgeschlagen wird bei gleichem Betrag. Weicht er ab, muss es dasselbe Lastschriftmandat sein, sonst kaeme nach einem
   * einzigen aufgeteilten Einkauf jeder weitere im selben Laden.
   *
   * @param buchungen sortiert nach Datum.
   * @param geteilt IDs der aufgeteilten Umsaetze.
   */
  public static List<Wiederholung> suchen(List<Buchung> buchungen, Set<Integer> geteilt)
  {
    List<Buchung> vorlagen = new ArrayList<>();
    List<Wiederholung> l = new ArrayList<>();
    for (Buchung b : buchungen)
    {
      if (geteilt.contains(b.id))
      {
        vorlagen.add(b);
        continue;
      }
      Wiederholung w = b.ausTeil ? null : vorlage(b, vorlagen);
      if (w != null && (w.gleicherBetrag() || mandat(b, w.vorlage)))
        l.add(w);
    }
    return l;
  }

  /** Die passende Vorlage oder null. Bei mehreren gilt die letzte mit gleichem Betrag, sonst die letzte. */
  public static Wiederholung vorlage(Buchung b, List<Buchung> vorlagen)
  {
    Wiederholung beste = null;
    for (int i = vorlagen.size() - 1; i >= 0; --i)
    {
      Buchung v = vorlagen.get(i);
      if (v.id == b.id || (v.betrag < 0) != (b.betrag < 0) || !partner(b, v))
        continue;
      Wiederholung w = new Wiederholung(b, v);
      if (w.gleicherBetrag())
        return w;
      if (beste == null)
        beste = w;
    }
    return beste;
  }

  private static boolean mandat(Buchung a, Buchung b)
  {
    return Partner.gleich(a.mandat, b.mandat) && Partner.gleich(a.glaeubiger, b.glaeubiger);
  }

  private static boolean partner(Buchung a, Buchung b)
  {
    return mandat(a, b) || Partner.gleich(a.iban, b.iban) || Partner.namePasst(a.name, b.name);
  }
}
