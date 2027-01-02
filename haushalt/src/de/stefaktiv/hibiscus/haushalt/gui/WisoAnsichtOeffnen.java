/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import de.willuhn.jameica.gui.Action;

/** Schaltet in die WISO-Ansicht. */
public class WisoAnsichtOeffnen implements Action
{
  @Override
  public void handleAction(Object context)
  {
    WisoAnsicht.ein();
  }
}
