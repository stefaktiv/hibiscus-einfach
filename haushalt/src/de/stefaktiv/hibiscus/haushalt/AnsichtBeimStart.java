/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt;

import de.stefaktiv.hibiscus.haushalt.gui.WisoAnsicht;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.messaging.SystemMessage;
import de.willuhn.jameica.system.Application;

/** Oeffnet nach dem Start wieder die WISO-Ansicht, wenn sie zuletzt an war. */
public class AnsichtBeimStart implements MessageConsumer
{
  @Override
  public Class<?>[] getExpectedMessageTypes()
  {
    return new Class[] { SystemMessage.class };
  }

  @Override
  public boolean autoRegister()
  {
    return true;
  }

  @Override
  public void handleMessage(Message m)
  {
    if (!Application.inServerMode() && ((SystemMessage) m).getStatusCode() == SystemMessage.SYSTEM_STARTED)
      WisoAnsicht.beimStart();
  }
}
