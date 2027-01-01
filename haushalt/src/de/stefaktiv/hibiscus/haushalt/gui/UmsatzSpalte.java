/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.List;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.willuhn.jameica.gui.extension.Extendable;
import de.willuhn.jameica.gui.extension.Extension;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.logging.Logger;

/** Zeigt in der Umsatzliste von Hibiscus, wie ein Umsatz aufgeteilt ist. Ohne Aufteilungen bleibt die Liste wie sie ist. */
public class UmsatzSpalte implements Extension
{
  @Override
  public void extend(Extendable e)
  {
    if (!(e instanceof TablePart))
      return;
    try
    {
      Map<Integer, List<Teil>> teile = Datenbank.teile();
      if (teile.isEmpty())
        return;
      Map<String, String> namen = Aufteilen.namen();
      ((TablePart) e).addColumn(new Column("id", "Aufgeteilt in", null, false, Column.ALIGN_LEFT, Column.SORT_BY_DISPLAY)
      {
        @Override
        public String getFormattedValue(Object wert, Object zeile)
        {
          try
          {
            List<Teil> l = zeile instanceof Umsatz ? teile.get(Integer.valueOf(((Umsatz) zeile).getID())) : null;
            return l == null ? "" : Aufteilen.text(l, namen);
          }
          catch (Exception x)
          {
            return "";
          }
        }
      });
    }
    catch (Exception x)
    {
      Logger.error("Haushalt: Umsatzliste konnte nicht erweitert werden", x);
    }
  }
}
