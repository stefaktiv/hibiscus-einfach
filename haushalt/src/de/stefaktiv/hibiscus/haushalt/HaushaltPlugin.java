/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.willuhn.jameica.plugin.AbstractPlugin;
import de.willuhn.logging.Logger;

/** Einstieg des Plugins. */
public class HaushaltPlugin extends AbstractPlugin
{
  @Override
  public void init()
  {
    // Ein Fehler hier darf den Start von Jameica nicht stoeren. Die Ansichten versuchen es erneut.
    try
    {
      Datenbank.vorbereiten();
      Automatik.planen();
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Tabellen konnten nicht angelegt werden", e);
    }
  }
}
