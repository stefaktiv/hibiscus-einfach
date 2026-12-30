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
package de.stefaktiv.hibiscus.einfach.messaging;

import de.stefaktiv.hibiscus.einfach.gui.Modus;
import de.stefaktiv.hibiscus.einfach.gui.Stil;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.messaging.SystemMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;

/**
 * Oeffnet nach dem Start von Jameica automatisch die einfache Ansicht.
 * Abschaltbar ueber <code>autostart=false</code> in der Datei
 * <code>cfg/de.stefaktiv.hibiscus.einfach.gui.Stil.properties</code>.
 */
public class StartupMessageConsumer implements MessageConsumer
{
  @Override
  public Class[] getExpectedMessageTypes()
  {
    return new Class[]{SystemMessage.class};
  }

  @Override
  public void handleMessage(Message message) throws Exception
  {
    if (Application.inServerMode())
      return;

    SystemMessage msg = (SystemMessage) message;
    if (msg.getStatusCode() != SystemMessage.SYSTEM_STARTED)
      return;

    if (!Stil.SETTINGS.getBoolean("autostart",true))
      return;

    // asyncExec, damit wir NACH der Jameica-Startseite drankommen.
    GUI.getDisplay().asyncExec(new Runnable() {
      @Override
      public void run()
      {
        try
        {
          Modus.einfach();
        }
        catch (Throwable e)
        {
          Logger.error("unable to open simple view",e);
        }
      }
    });
  }

  @Override
  public boolean autoRegister()
  {
    return true;
  }
}
