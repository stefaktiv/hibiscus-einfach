/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import de.stefaktiv.hibiscus.haushalt.gui.PaypalEinrichten;
import de.willuhn.annotation.Lifecycle;
import de.willuhn.annotation.Lifecycle.Type;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.parts.InfoPanel;
import de.willuhn.jameica.hbci.accounts.AccountProvider;

/** Bietet PayPal an, wenn in Hibiscus ein neuer Bankzugang angelegt wird. */
@Lifecycle(Type.CONTEXT)
public class PaypalKontoart implements AccountProvider
{
  @Override
  public String getName()
  {
    return "PayPal mit API-Signatur (Haushalt)";
  }

  @Override
  public InfoPanel getInfo()
  {
    InfoPanel p = new InfoPanel();
    p.setTitle(getName());
    p.setText("Ruft Stand und Umsätze eines PayPal-Kontos ab, auch bei manchen Privatkonten.");
    p.setComment("Nötig sind API-Benutzername, API-Passwort und Signatur aus deinem PayPal-Konto.");
    p.setIcon("internet-web-browser.png");
    return p;
  }

  @Override
  public void create()
  {
    GUI.startView(PaypalEinrichten.class, null);
  }
}
