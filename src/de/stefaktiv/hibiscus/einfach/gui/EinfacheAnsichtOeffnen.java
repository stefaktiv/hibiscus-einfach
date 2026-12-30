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
 * Action zum Oeffnen der einfachen Ansicht (Menue/Navigation).
 */
public class EinfacheAnsichtOeffnen implements Action
{
  @Override
  public void handleAction(Object context) throws ApplicationException
  {
    Modus.einfach();
  }
}
