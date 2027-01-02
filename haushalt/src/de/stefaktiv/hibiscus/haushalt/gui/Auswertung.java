/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.stefaktiv.hibiscus.haushalt.daten.Verknuepfungen;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.hbci.server.UmsatzTypUtil;
import de.willuhn.jameica.hbci.server.UmsatzUtil;

/** Gebuchte Umsaetze mit ihren Kategorien. Ein aufgeteilter Umsatz zaehlt mit seinen Teilen. */
final class Auswertung
{
  /** Ein Umsatz oder der Teil eines aufgeteilten Umsatzes. */
  static class Anteil
  {
    Umsatz umsatz;
    LocalDate datum;
    /** null = ohne Kategorie. */
    String kategorieId;
    double betrag;
    String notiz;
    boolean teil;
  }

  final Map<String, UmsatzTyp> kategorien = new HashMap<>();
  final List<Anteil> anteile = new ArrayList<>();
  final Map<Integer, List<Teil>> teile;
  private final Map<String, String> eltern = new HashMap<>();

  Auswertung(LocalDate von, LocalDate bis) throws Exception
  {
    DBIterator<UmsatzTyp> t = UmsatzTypUtil.getAll();
    while (t.hasNext())
    {
      UmsatzTyp u = t.next();
      kategorien.put(u.getID(), u);
      if (u.getParent() != null)
        eltern.put(u.getID(), ((UmsatzTyp) u.getParent()).getID());
    }
    teile = Datenbank.teile();
    // Steht dieselbe Zahlung auf zwei Konten, zaehlt sie nur einmal
    Set<Integer> still = Verknuepfungen.lesen().still;
    DBIterator<?> l = UmsatzUtil.getUmsaetze();
    l.addFilter("datum >= ?", java.sql.Date.valueOf(von));
    l.addFilter("datum <= ?", java.sql.Date.valueOf(bis));
    while (l.hasNext())
    {
      Umsatz u = (Umsatz) l.next();
      if (u.hasFlag(Umsatz.FLAG_NOTBOOKED) || still.contains(Integer.valueOf(u.getID())))
        continue;
      List<Teil> x = teile.get(Integer.valueOf(u.getID()));
      if (x != null)
        for (Teil y : x)
          dazu(u, y.kategorieId, y.cent / 100.0, y.notiz, true);
      else
        dazu(u, u.getUmsatzTyp() == null ? null : u.getUmsatzTyp().getID(), u.getBetrag(), u.getKommentar(), false);
    }
  }

  private void dazu(Umsatz u, String kategorie, double betrag, String notiz, boolean teil) throws Exception
  {
    Anteil a = new Anteil();
    a.umsatz = u;
    a.datum = new java.sql.Date(u.getDatum().getTime()).toLocalDate();
    a.kategorieId = kategorien.containsKey(kategorie) ? kategorie : null;
    a.betrag = betrag;
    a.notiz = notiz;
    a.teil = teil;
    anteile.add(a);
  }

  /** Die Kategorie und alle darueber. */
  Set<String> pfad(String id)
  {
    Set<String> l = new LinkedHashSet<>();
    for (String i = id; i != null && l.add(i);)
      i = eltern.get(i);
    return l;
  }

  /** true, wenn die Kategorie die andere ist oder unter ihr liegt. */
  boolean unter(String id, String oben)
  {
    return pfad(id).contains(oben);
  }

  /** Summe der Kategorie und ihrer Unterkategorien. */
  double summe(String kategorie)
  {
    return anteile.stream().filter(a -> unter(a.kategorieId, kategorie)).mapToDouble(a -> a.betrag).sum();
  }

  /** In Hibiscus laesst sich eine Kategorie von Auswertungen ausnehmen. */
  boolean ignoriert(String id) throws Exception
  {
    for (String i : pfad(id))
      if (kategorien.containsKey(i) && kategorien.get(i).hasFlag(UmsatzTyp.FLAG_SKIP_REPORTS))
        return true;
    return false;
  }

  String name(String id) throws Exception
  {
    return id == null ? "(ohne Kategorie)" : kategorien.get(id).getPath(" / ");
  }
}
