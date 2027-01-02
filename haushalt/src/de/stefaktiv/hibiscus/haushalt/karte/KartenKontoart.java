/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import de.stefaktiv.hibiscus.haushalt.gui.KarteEinrichten;
import de.willuhn.annotation.Lifecycle;
import de.willuhn.annotation.Lifecycle.Type;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.parts.InfoPanel;
import de.willuhn.jameica.hbci.accounts.AccountProvider;

/** Bietet die Amazon Visa an, wenn in Hibiscus ein neuer Bankzugang angelegt wird. */
@Lifecycle(Type.CONTEXT)
public class KartenKontoart implements AccountProvider
{
  @Override
  public String getName()
  {
    return "Amazon Visa (Haushalt)";
  }

  @Override
  public InfoPanel getInfo()
  {
    InfoPanel p = new InfoPanel();
    p.setTitle(getName());
    p.setText("Ruft Stand und Umsätze der Amazon Visa von Openbank Pay (früher Zinia) ab.");
    p.setComment("Nötig sind E-Mail-Adresse und 4-stellige PIN von Openbank Pay.");
    p.setIcon("gcr-smart-card.png");
    return p;
  }

  @Override
  public void create()
  {
    GUI.startView(KarteEinrichten.class, null);
  }
}
