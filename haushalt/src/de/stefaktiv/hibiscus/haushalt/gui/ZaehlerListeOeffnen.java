/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;

/** Oeffnet die Liste der Zaehler. */
public class ZaehlerListeOeffnen implements Action
{
  @Override
  public void handleAction(Object context)
  {
    GUI.startView(ZaehlerListe.class, null);
  }
}
