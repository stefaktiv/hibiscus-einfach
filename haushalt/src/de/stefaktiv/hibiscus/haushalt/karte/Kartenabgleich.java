/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Vergleicht die Umsaetze von Zinia mit denen, die schon in Hibiscus stehen. */
public class Kartenabgleich
{
  /** Vorhandener Umsatz des Kontos. */
  public static class Vorhanden
  {
    public final LocalDate datum;
    public final LocalDate valuta;
    public final long cent;
    /** Nummer von Zinia oder null, zum Beispiel nach dem Einlesen aus WISO. */
    public final String code;
    public final boolean vorgemerkt;

    public Vorhanden(LocalDate datum, LocalDate valuta, long cent, String code, boolean vorgemerkt)
    {
      this.datum = datum;
      this.valuta = valuta == null ? datum : valuta;
      this.cent = cent;
      this.code = code;
      this.vorgemerkt = vorgemerkt;
    }

    private long abstand(Kartenumsatz u)
    {
      return Math.min(Math.abs(ChronoUnit.DAYS.between(datum, u.datum)), Math.abs(ChronoUnit.DAYS.between(valuta, u.valuta)));
    }
  }

  /** Fehlt in Hibiscus. Der aelteste Umsatz zuerst. */
  public final List<Kartenumsatz> neu = new ArrayList<>();
  /** War bisher vorgemerkt und wird auf den neuen Stand gebracht. */
  public final Map<Vorhanden, Kartenumsatz> aendern = new LinkedHashMap<>();
  /** War vorgemerkt, und Zinia kennt es nicht mehr. */
  public final List<Vorhanden> weg = new ArrayList<>();

  /**
   * @param geliefert die neuesten zuerst, so wie Zinia sie liefert.
   * @param von erster abgerufener Tag. Was davor liegt, bleibt unberuehrt.
   */
  public Kartenabgleich(List<Kartenumsatz> geliefert, List<Vorhanden> vorhanden, LocalDate von)
  {
    Map<String, Vorhanden> codes = new HashMap<>();
    List<Vorhanden> ohne = new ArrayList<>();
    for (Vorhanden v : vorhanden)
      if (v.code != null && !v.code.isBlank())
        codes.put(v.code, v);
      else if (!v.vorgemerkt)
        ohne.add(v);
    for (int i = geliefert.size() - 1; i >= 0; i--)
    {
      Kartenumsatz u = geliefert.get(i);
      Vorhanden v = codes.get(u.id);
      if (v == null)
        neu.add(u);
      else if (v.vorgemerkt)
        aendern.put(v, u);
    }
    // Umsaetze ohne Nummer: gleicher Betrag, hoechstens drei Tage Abstand. Erst die taggenauen, damit keiner dem anderen den Treffer wegnimmt
    for (int tage = 0; tage <= 3; tage++)
    {
      int grenze = tage;
      neu.removeIf(u -> {
        if (u.vorgemerkt)
          return false;
        for (Vorhanden v : ohne)
          if (v.cent == u.cent && v.abstand(u) == grenze)
            return ohne.remove(v);
        return false;
      });
    }
    neu.sort(java.util.Comparator.comparing(u -> u.datum));
    for (Vorhanden v : vorhanden)
      if (v.vorgemerkt && !aendern.containsKey(v) && !v.datum.isBefore(von))
        weg.add(v);
  }

  /** Um so viel aendert sich der Stand des Kontos durch diesen Abruf. */
  public long summe()
  {
    return neu.stream().filter(u -> !u.vorgemerkt).mapToLong(u -> u.cent).sum()
        + aendern.values().stream().filter(u -> !u.vorgemerkt).mapToLong(u -> u.cent).sum();
  }
}
