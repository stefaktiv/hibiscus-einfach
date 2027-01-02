/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Regel;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;

/** Wendet die Regeln auf Umsaetze an. Passt der Betrag nicht, wird nicht aufgeteilt, sondern der Umsatz zur Pruefung gemeldet. */
public final class Regelwerk
{
  /** Aufteilung je Umsatz. */
  public final Map<Buchung, List<Teil>> aufteilen = new LinkedHashMap<>();
  /** Umsaetze, die eine Regel erkennt, deren Betrag aber nicht passt. */
  public final Map<Buchung, Regel> pruefen = new LinkedHashMap<>();

  /** @param gesperrt IDs der Umsaetze, die schon aufgeteilt sind oder nicht aufgeteilt werden sollen. */
  public Regelwerk(List<Regel> regeln, List<Buchung> buchungen, Set<Integer> gesperrt)
  {
    List<Regel> l = new ArrayList<>(regeln);
    l.removeIf(r -> !r.aktiv);
    // Feste Betraege vor Regeln mit Rest, die neuere Regel zuerst
    l.sort(Comparator.comparing((Regel r) -> r.teile.stream().anyMatch(t -> t.rest)).thenComparing(r -> r.ab, Comparator.reverseOrder()));
    for (Buchung b : buchungen)
    {
      if (gesperrt.contains(b.id) || b.ausTeil)
        continue;
      for (Regel r : l)
      {
        if (b.datum.isBefore(r.ab) || !erkennt(r, b))
          continue;
        List<Teil> t = teile(r, b);
        if (t != null)
        {
          aufteilen.put(b, t);
          pruefen.remove(b);
          break;
        }
        pruefen.putIfAbsent(b, r);
      }
    }
  }

  /** true, wenn die Regel mindestens ein Merkmal des Zahlungspartners oder Zwecks hat. */
  public static boolean bestimmt(Regel r)
  {
    for (String s : new String[] { r.name, r.iban, r.glaeubiger, r.mandat, r.suchtext })
      if (!Partner.eng(s).isEmpty())
        return true;
    return false;
  }

  /** Prueft alle Merkmale ausser Betrag und Datum. */
  public static boolean erkennt(Regel r, Buchung b)
  {
    return bestimmt(r) && (r.kontoId == null || r.kontoId == b.kontoId) && leerOderGleich(r.iban, b.iban)
        && leerOderGleich(r.glaeubiger, b.glaeubiger) && leerOderGleich(r.mandat, b.mandat) && Partner.eng(b.zweck).contains(Partner.eng(r.suchtext))
        && (Partner.eng(b.name).contains(Partner.eng(r.name)) || Partner.namePasst(r.name, b.name));
  }

  private static boolean leerOderGleich(String regel, String wert)
  {
    return Partner.eng(regel).isEmpty() || Partner.gleich(regel, wert);
  }

  /** Die Teile fuer diesen Umsatz oder null, wenn die Betraege nicht passen. */
  public static List<Teil> teile(Regel r, Buchung b)
  {
    long cent = WisoAbgleich.cent(b.betrag);
    long rest = cent;
    Teil auffangen = null;
    for (Teil t : r.teile)
      if (t.rest)
        auffangen = t;
      else
        rest -= t.cent;
    // Eine Regel fuer Abbuchungen gilt nicht fuer Gutschriften. Geht der Rest in die Gegenrichtung, sind die festen Betraege zu hoch
    if (cent == 0 || r.teile.size() < 2 || Long.signum(cent - rest) != Long.signum(cent)
        || (rest != 0 && (auffangen == null || Long.signum(rest) != Long.signum(cent))))
      return null;
    List<Teil> l = new ArrayList<>();
    for (Teil t : r.teile)
      if (!t.rest || rest != 0)
        l.add(new Teil(t.rest ? rest : t.cent, t.kategorieId, t.notiz));
    return l;
  }
}
