/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.datasource.rmi.DBService;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.messaging.ObjectChangedMessage;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;

/**
 * Wie in WISO steht ein aufgeteilter Umsatz in der Kategorie "Splitbuchung", sonst saehe er in Hibiscus aus wie nicht
 * zugeordnet. Die Kategorie ist von den Auswertungen in Hibiscus ausgenommen, weil nur die Teile zaehlen.
 */
public final class Splitkategorie
{
  public static final String NAME = "Splitbuchung";

  private Splitkategorie()
  {
  }

  /** Vergibt die Kategorie, wo sie fehlt, und nimmt sie weg, wo nichts mehr aufgeteilt ist. Andere Kategorien bleiben. */
  public static synchronized void abgleichen()
  {
    try
    {
      Set<Integer> geteilt = Datenbank.teile().keySet();
      UmsatzTyp typ = suchen(NAME);
      if (geteilt.isEmpty() && typ == null)
        return;
      List<Integer> dazu = new ArrayList<>(geteilt);
      dazu.retainAll(new HashSet<>(Datenbank.umsaetzeMitKategorie(null)));
      List<Integer> weg = typ == null ? new ArrayList<>() : Datenbank.umsaetzeMitKategorie(typ.getID());
      weg.removeAll(geteilt);
      if (dazu.isEmpty() && weg.isEmpty())
        return;
      if (typ == null)
        typ = anlegen(NAME, "Vergibt das Plugin Haushalt an aufgeteilte Umsätze. Es zählen die Kategorien der Teile.");
      for (Integer id : dazu)
        setzen(id, typ);
      for (Integer id : weg)
        setzen(id, null);
      Logger.info("Haushalt: Kategorie " + NAME + " bei " + dazu.size() + " Umsaetzen vergeben, bei " + weg.size() + " entfernt");
    }
    catch (Exception e)
    {
      // Nur die Anzeige in Hibiscus haengt daran. Beim naechsten Start wird es wieder versucht
      Logger.error("Haushalt: Kategorie " + NAME + " konnte nicht vergeben werden", e);
    }
  }

  static UmsatzTyp suchen(String name) throws Exception
  {
    DBIterator<?> i = Settings.getDBService().createList(UmsatzTyp.class);
    while (i.hasNext())
    {
      UmsatzTyp t = (UmsatzTyp) i.next();
      if (t.getParent() == null && name.equalsIgnoreCase(t.getName()))
        return t;
    }
    return null;
  }

  /** Kategorie, die Hibiscus nicht auswertet. */
  static UmsatzTyp anlegen(String name, String kommentar) throws Exception
  {
    UmsatzTyp t = (UmsatzTyp) Settings.getDBService().createObject(UmsatzTyp.class, null);
    t.setName(name);
    t.setTyp(UmsatzTyp.TYP_EGAL);
    t.setFlags(UmsatzTyp.FLAG_SKIP_REPORTS);
    t.setKommentar(kommentar);
    t.store();
    return t;
  }

  static void setzen(Integer id, UmsatzTyp typ) throws Exception
  {
    DBService db = Settings.getDBService();
    Umsatz u = (Umsatz) db.createObject(Umsatz.class, id.toString());
    u.setUmsatzTyp(typ);
    u.store();
    Application.getMessagingFactory().sendMessage(new ObjectChangedMessage(u));
  }
}
