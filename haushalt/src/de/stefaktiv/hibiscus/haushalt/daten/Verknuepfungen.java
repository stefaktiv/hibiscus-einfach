/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.paypal.Zugang;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.system.Settings;
import de.willuhn.logging.Logger;

/**
 * Gespeicherte Verknuepfungen. Umsaetze, die nicht zaehlen, bekommen eine Kategorie, die Hibiscus nicht auswertet. Eine
 * Kategorie, die schon da ist, bleibt.
 */
public final class Verknuepfungen
{
  public static final String NAME = "Verknüpfte Zahlung";
  private static final Settings EINSTELLUNGEN = new Settings(Verknuepfungen.class);
  private static final String AUTOMATISCH = "automatisch";
  private static final String ABBUCHUNGSKONTO = "abbuchungskonto";
  /** Beim Abruf reicht ein Blick auf die letzten Wochen. */
  private static final int TAGE = 90;

  /** Je ID eines beteiligten Umsatzes seine Verknuepfung. */
  public final Map<Integer, Paar> paare = new HashMap<>();
  /** Umsaetze, die in Auswertungen nicht zaehlen. */
  public final Set<Integer> still;

  private Verknuepfungen() throws Exception
  {
    Map<Integer, Paar> gruppen = Datenbank.verbund();
    for (Paar x : gruppen.values())
      for (Buchung b : alle(x))
        paare.put(b.id, x);
    Set<Integer> mit = new HashSet<>();
    if (!gruppen.isEmpty())
    {
      UmsatzTyp typ = Splitkategorie.suchen(NAME);
      mit.addAll(Datenbank.teile().keySet());
      for (int id : paare.keySet())
        for (Buchung b : alle(paare.get(id)))
          if (b.id == id && b.kategorieId != null && (typ == null || !b.kategorieId.equals(typ.getID())))
            mit.add(id);
    }
    still = Verbund.still(gruppen, mit);
  }

  public static Verknuepfungen lesen() throws Exception
  {
    return new Verknuepfungen();
  }

  public static List<Buchung> alle(Paar x)
  {
    List<Buchung> l = new ArrayList<>();
    l.add(x.abbuchung);
    l.addAll(x.zahlungen);
    if (x.einzahlung != null)
      l.add(x.einzahlung);
    return l;
  }

  public static Set<Integer> dienste() throws Exception
  {
    Set<Integer> l = new HashSet<>();
    for (Konto k : Zugang.konten())
      l.add(Integer.valueOf(k.getID()));
    return l;
  }

  /** Was noch nicht verknuepft ist, aber zusammengehoert. */
  public static Verbund suchen(LocalDate ab) throws Exception
  {
    Set<Integer> dienste = dienste();
    return new Verbund(dienste.isEmpty() ? List.of() : Datenbank.buchungen(ab), dienste, abbuchungskonto(), Datenbank.verbundIds());
  }

  /** ID des Kontos, von dem PayPal abbucht, oder null fuer alle Konten. */
  public static Integer abbuchungskonto() throws Exception
  {
    String id = EINSTELLUNGEN.getString(ABBUCHUNGSKONTO, null);
    if (id != null)
      for (Konto k : KontoUtil.getKonten(KontoFilter.ALL))
        if (k.getID().equals(id))
          return Integer.valueOf(id);
    return null;
  }

  /** @param k Konto oder null fuer alle. */
  public static void abbuchungskonto(Konto k) throws Exception
  {
    EINSTELLUNGEN.setAttribute(ABBUCHUNGSKONTO, k == null ? null : k.getID());
  }

  public static boolean automatisch()
  {
    return EINSTELLUNGEN.getBoolean(AUTOMATISCH, false);
  }

  public static void automatisch(boolean b)
  {
    EINSTELLUNGEN.setAttribute(AUTOMATISCH, b);
  }

  /** Nach einem Abruf: verknuepft, wo es sicher ist. @return Anzahl. */
  public static int nachAbruf() throws Exception
  {
    if (!automatisch())
      return 0;
    List<Paar> l = new ArrayList<>(suchen(LocalDate.now().minusDays(TAGE)).paare);
    l.removeIf(x -> !x.sicher);
    if (!l.isEmpty())
      Datenbank.verknuepfen(l);
    return l.size();
  }

  /** Vergibt die Kategorie, wo sie fehlt, und nimmt sie weg, wo der Umsatz wieder zaehlt. */
  public static synchronized void abgleichen()
  {
    try
    {
      UmsatzTyp typ = Splitkategorie.suchen(NAME);
      Verknuepfungen v = new Verknuepfungen();
      if (typ == null && v.still.isEmpty())
        return;
      List<Integer> weg = typ == null ? new ArrayList<>() : Datenbank.umsaetzeMitKategorie(typ.getID());
      weg.removeAll(v.still);
      Collection<Integer> dazu = new ArrayList<>();
      for (int id : v.still)
        for (Buchung b : alle(v.paare.get(id)))
          if (b.id == id && b.kategorieId == null)
            dazu.add(id);
      if (!dazu.isEmpty() && typ == null)
        typ = Splitkategorie.anlegen(NAME, "Vergibt das Plugin Haushalt an Umsätze, die schon auf einem anderen Konto zählen.");
      for (Integer id : dazu)
        Splitkategorie.setzen(id, typ);
      for (Integer id : weg)
        Splitkategorie.setzen(id, null);
      if (!dazu.isEmpty() || !weg.isEmpty())
        Logger.info("Haushalt: Kategorie " + NAME + " bei " + dazu.size() + " Umsaetzen vergeben, bei " + weg.size() + " entfernt");
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Kategorie " + NAME + " konnte nicht vergeben werden", e);
    }
  }
}
