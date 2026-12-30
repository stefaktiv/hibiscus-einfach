/**********************************************************************
 *
 * Hibiscus Einfach - seniorengerechte Oberflaeche fuer Hibiscus
 * Copyright (c) 2026 stefaktiv
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version. See the file LICENSE for details.
 *
 * Inoffizielles Zusatz-Plugin, kein Bestandteil von Hibiscus/Jameica.
 *
 **********************************************************************/
package de.stefaktiv.hibiscus.einfach;

import de.willuhn.jameica.plugin.AbstractPlugin;
import de.willuhn.jameica.system.Customizing;
import de.willuhn.logging.Logger;

/**
 * Plugin-Klasse der vereinfachten Hibiscus-Oberflaeche.
 * Die eigentliche Logik steckt in den GUI-Klassen; beim Start von Jameica
 * sorgt {@link de.stefaktiv.hibiscus.einfach.messaging.StartupMessageConsumer} dafuer,
 * dass automatisch die einfache Ansicht geoeffnet wird.
 */
public class EinfachPlugin extends AbstractPlugin
{
  /**
   * Beim Beenden die Navigation wieder als "sichtbar" speichern.
   * Sollte das Plugin beim naechsten Start aus irgendeinem Grund nicht laufen,
   * landet man so in der normalen Hibiscus-Oberflaeche MIT Navigation - und nicht
   * in einer Sackgasse. Laeuft das Plugin, blendet es die Navigation wieder aus.
   */
  @Override
  public void shutDown()
  {
    try
    {
      Customizing.SETTINGS.setAttribute("application.hidenavigation",false);
    }
    catch (Throwable t)
    {
      Logger.warn("unable to reset navigation setting: " + t);
    }
  }
}
