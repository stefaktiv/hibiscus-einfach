/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;

/** Oeffnet die Einrichtung der Amazon Visa. */
public class KarteOeffnen implements Action
{
  @Override
  public void handleAction(Object context)
  {
    GUI.startView(KarteEinrichten.class, null);
  }
}
