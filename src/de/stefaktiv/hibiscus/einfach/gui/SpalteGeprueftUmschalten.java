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
package de.stefaktiv.hibiscus.einfach.gui;

import de.willuhn.jameica.gui.Action;
import de.willuhn.util.ApplicationException;

/**
 * Helfer-Funktion: blendet die Spalte "Geprueft" in der Umsatzliste der
 * einfachen Ansicht ein oder aus (Standard: ausgeblendet).
 * Erreichbar ueber den Navigationsbaum (nur in der Helfer-Ansicht sichtbar).
 */
public class SpalteGeprueftUmschalten implements Action
{
  @Override
  public void handleAction(Object context) throws ApplicationException
  {
    boolean neu = !Stil.isSpalteGeprueft();
    Stil.setSpalteGeprueft(neu);
    GrosserDialog.mitteilung("Spalte „Geprüft“",
        neu ? "Die Spalte „Geprüft“ wird in der einfachen Ansicht jetzt angezeigt.\n\nTastenkürzel: Alt+G (geprüft), Strg+Alt+G (ungeprüft); außerdem über die rechte Maustaste."
            : "Die Spalte „Geprüft“ wird in der einfachen Ansicht jetzt nicht mehr angezeigt.");
  }
}
