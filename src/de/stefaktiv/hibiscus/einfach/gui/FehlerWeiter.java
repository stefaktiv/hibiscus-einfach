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

import java.lang.reflect.Field;
import java.util.List;

import de.willuhn.jameica.hbci.synchronize.SynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.SynchronizeEngine;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.messaging.MessagingQueue;
import de.willuhn.jameica.messaging.QueryMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ProgressMonitor;

/**
 * Beim Abruf aller Konten: Schlaegt der Abruf eines Kontos fehl, fragt Hibiscus
 * normalerweise in einem kleinen Fenster "Synchronisierung fehlgeschlagen. Moechten
 * Sie den Vorgang dennoch fortsetzen?". Fuer die Bedienerin ist das verwirrend.
 *
 * Waehrend des Sammelabrufs wird die Frage deshalb vom Plugin beantwortet: Es geht
 * mit den uebrigen Konten weiter, der Fehler wird gezaehlt und am Ende in der
 * Statuszeile gemeldet (Einzelheiten im Protokoll unter "Details ...").
 *
 * Technik: Der Hibiscus-Consumer auf der Queue {@link SynchronizeBackend#QUEUE_ERROR}
 * wird voruebergehend abgemeldet und danach wieder angemeldet. Da Jameica keine
 * Funktion zum Auflisten der Consumer hat, wird er per Reflection gesucht. Klappt
 * das nicht, bleibt alles wie in Hibiscus ueblich (die Frage erscheint).
 */
public class FehlerWeiter
{
  private final static String HIBISCUS_CONSUMER = "SynchronizeErrorMessageConsumer";

  private static MessageConsumer original = null;
  private static int fehler = 0;

  private final static MessageConsumer EIGENER = new MessageConsumer()
  {
    @Override
    public Class[] getExpectedMessageTypes()
    {
      return new Class[]{QueryMessage.class};
    }

    @Override
    public void handleMessage(Message message) throws Exception
    {
      fehler++;
      Logger.warn("synchronization error during \"all accounts\" - continuing with the remaining accounts");
      ((QueryMessage) message).setData(Boolean.TRUE);
    }

    @Override
    public boolean autoRegister()
    {
      return false;
    }
  };

  /**
   * Schaltet am Ende des Sammelabrufs automatisch zurueck - auch dann, wenn die
   * einfache Ansicht in der Zwischenzeit verlassen wurde.
   */
  private final static MessageConsumer ENDE = new MessageConsumer()
  {
    @Override
    public Class[] getExpectedMessageTypes()
    {
      return new Class[]{QueryMessage.class};
    }

    @Override
    public void handleMessage(Message message) throws Exception
    {
      Object data = ((QueryMessage) message).getData();
      if (!(data instanceof Integer))
        return;
      int s = ((Integer) data).intValue();
      if (s == ProgressMonitor.STATUS_DONE || s == ProgressMonitor.STATUS_ERROR || s == ProgressMonitor.STATUS_CANCEL)
      {
        // Nicht direkt hier abmelden: Jameica stellt die Nachricht gerade noch an die
        // uebrigen Empfaenger zu. Ein Abmelden waehrend der Zustellung koennte dazu
        // fuehren, dass der naechste Empfaenger (die Hauptansicht) uebersprungen wird.
        de.willuhn.jameica.gui.GUI.getDisplay().asyncExec(() -> {
          deaktivieren();
          BankProtokoll.setSammeln(false);
        });
      }
    }

    @Override
    public boolean autoRegister()
    {
      return false;
    }
  };

  /**
   * Ab jetzt Fehler einzelner Konten selbst beantworten ("weitermachen").
   */
  public static synchronized void aktivieren()
  {
    fehler = 0;
    if (original != null)
      return; // ist schon aktiv

    try
    {
      MessagingQueue queue = Application.getMessagingFactory().getMessagingQueue(SynchronizeBackend.QUEUE_ERROR);
      MessageConsumer hibiscus = finde(queue);
      if (hibiscus == null)
      {
        Logger.info("hibiscus error consumer not found - keeping default behaviour");
        return;
      }
      queue.unRegisterMessageConsumer(hibiscus);
      original = hibiscus;
      queue.registerMessageConsumer(EIGENER);
      Application.getMessagingFactory().getMessagingQueue(SynchronizeEngine.STATUS).registerMessageConsumer(ENDE);
    }
    catch (Throwable t)
    {
      Logger.warn("unable to replace error consumer - keeping default behaviour: " + t);
    }
  }

  /**
   * Stellt das normale Verhalten von Hibiscus wieder her.
   */
  public static synchronized void deaktivieren()
  {
    if (original == null)
      return;
    try
    {
      MessagingQueue queue = Application.getMessagingFactory().getMessagingQueue(SynchronizeBackend.QUEUE_ERROR);
      queue.unRegisterMessageConsumer(EIGENER);
      queue.registerMessageConsumer(original);
      Application.getMessagingFactory().getMessagingQueue(SynchronizeEngine.STATUS).unRegisterMessageConsumer(ENDE);
    }
    catch (Throwable t)
    {
      Logger.error("unable to restore error consumer",t);
    }
    finally
    {
      original = null;
    }
  }

  /**
   * @return Anzahl der Konten, bei denen seit {@link #aktivieren()} ein Fehler auftrat
   * und trotzdem weitergemacht wurde.
   */
  public static int getFehler()
  {
    return fehler;
  }

  /**
   * Sucht den Hibiscus-Consumer in der Queue.
   */
  private static MessageConsumer finde(MessagingQueue queue) throws Exception
  {
    Class<?> c = queue.getClass();
    while (c != null)
    {
      try
      {
        Field f = c.getDeclaredField("consumers");
        f.setAccessible(true);
        Object o = f.get(queue);
        if (o instanceof List)
        {
          for (Object mc : (List<?>) o)
          {
            if (mc instanceof MessageConsumer && mc.getClass().getName().endsWith(HIBISCUS_CONSUMER))
              return (MessageConsumer) mc;
          }
        }
        return null;
      }
      catch (NoSuchFieldException e)
      {
        c = c.getSuperclass();
      }
    }
    return null;
  }
}
