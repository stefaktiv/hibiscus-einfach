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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.action.Synchronize;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Kontoauszug;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.hbci.synchronize.SynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.SynchronizeEngine;
import de.willuhn.jameica.hbci.synchronize.Synchronization;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJobKontoauszug;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJobKontoauszugPdf;
import de.willuhn.jameica.services.BeanService;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Ruft fuer ALLE aktiven Online-Konten in einem Durchgang ab:
 * <ul>
 *   <li>Saldo und Umsaetze</li>
 *   <li>elektronische Kontoauszuege (PDF) - aber nur bei Konten, deren Bank das
 *       laut Bankparametern unterstuetzt</li>
 * </ul>
 * Die Auftraege werden nach Zugangsverfahren (Backend) gruppiert und ueber die
 * Hibiscus-Aktion {@link Synchronize} nacheinander ausgefuehrt - genau so, wie es
 * Hibiscus bei "Synchronisierung starten" selbst macht. Die Synchronisierungs-
 * einstellungen der einzelnen Konten werden dabei bewusst uebergangen ("force"),
 * damit wirklich alles abgerufen wird.
 */
public class AlleKontenAbrufen
{
  /**
   * Was abgerufen wird.
   */
  public static class Plan
  {
    /** Anzahl Konten, deren Umsaetze abgerufen werden. */
    public int umsaetze = 0;
    /** Anzahl Konten, deren Kontoauszuege abgerufen werden. */
    public int auszuege = 0;
  }

  /**
   * Startet den Abruf. Kehrt sofort zurueck, der Abruf laeuft im Hintergrund.
   * Das Ende wird ueber die Queue {@link SynchronizeEngine#STATUS} gemeldet.
   * @return was abgerufen wird.
   * @throws ApplicationException wenn es nichts abzurufen gibt oder der Start fehlschlaegt.
   */
  public static Plan starten() throws ApplicationException
  {
    Plan plan = new Plan();
    Map<SynchronizeBackend,List<SynchronizeJob>> jobs = new LinkedHashMap<SynchronizeBackend,List<SynchronizeJob>>();

    try
    {
      BeanService bs = Application.getBootLoader().getBootable(BeanService.class);
      SynchronizeEngine engine = bs.get(SynchronizeEngine.class);

      for (Konto k : KontoUtil.getKonten(KontoFilter.ONLINE))
      {
        // 1. Saldo und Umsaetze
        SynchronizeJob umsatz = erzeugen(engine,SynchronizeJobKontoauszug.class,k,jobs);
        if (umsatz != null)
        {
          umsatz.setContext(SynchronizeJobKontoauszug.CTX_FORCE_SALDO,true);
          umsatz.setContext(SynchronizeJobKontoauszug.CTX_FORCE_UMSATZ,true);
          plan.umsaetze++;
        }

        // 2. Elektronische Kontoauszuege - nur wenn die Bank sie anbietet
        SynchronizeJob pdf = erzeugen(engine,SynchronizeJobKontoauszugPdf.class,k,jobs);
        if (pdf != null)
        {
          pdf.setContext(SynchronizeJobKontoauszugPdf.CTX_FORCE,true);
          plan.auszuege++;
        }
      }
    }
    catch (Exception e)
    {
      Logger.error("unable to prepare synchronization of all accounts",e);
      throw new ApplicationException("Der Abruf konnte nicht vorbereitet werden.");
    }

    if (jobs.isEmpty())
      throw new ApplicationException("Es ist kein Konto eingerichtet, das bei der Bank abgerufen werden kann.");

    List<Synchronization> list = new ArrayList<Synchronization>();
    for (Map.Entry<SynchronizeBackend,List<SynchronizeJob>> e : jobs.entrySet())
    {
      Synchronization s = new Synchronization();
      s.setBackend(e.getKey());
      s.setJobs(e.getValue());
      list.add(s);
    }

    Logger.info("synchronizing all accounts: " + plan.umsaetze + " account(s) with transactions, " + plan.auszuege + " with statements, " + list.size() + " backend(s)");
    new Synchronize().handleAction(list);
    return plan;
  }

  /**
   * Erzeugt einen Auftrag, sofern das Konto ihn unterstuetzt, und ordnet ihn seinem Backend zu.
   * @return der Auftrag oder NULL, wenn nicht unterstuetzt.
   */
  private static SynchronizeJob erzeugen(SynchronizeEngine engine, Class<? extends SynchronizeJob> type, Konto k, Map<SynchronizeBackend,List<SynchronizeJob>> jobs)
  {
    try
    {
      if (!engine.supports(type,k))
        return null;

      SynchronizeBackend backend = engine.getBackend(type,k);

      // getBackend() liefert bei fest zugeordnetem Zugangsverfahren das Backend auch dann,
      // wenn es den Auftrag gar nicht kann. Daher hier nochmal explizit pruefen
      // (bei Kontoauszuegen: unterstuetzt die Bank das laut Bankparametern?).
      if (backend == null || !backend.supports(type,k))
        return null;

      SynchronizeJob job = backend.create(type,k);
      job.setContext(SynchronizeJob.CTX_ENTITY,k);

      List<SynchronizeJob> l = jobs.get(backend);
      if (l == null)
      {
        l = new ArrayList<SynchronizeJob>();
        jobs.put(backend,l);
      }
      l.add(job);
      return job;
    }
    catch (Exception e)
    {
      Logger.warn("skipping " + type.getSimpleName() + " for account: " + e.getMessage());
      return null;
    }
  }

  /**
   * Liefert die Anzahl der in Hibiscus gespeicherten elektronischen Kontoauszuege.
   * Dient dazu, nach dem Abruf zu melden, wie viele neu hinzugekommen sind.
   * @return Anzahl oder -1, wenn nicht ermittelbar.
   */
  public static int anzahlKontoauszuege()
  {
    try
    {
      return Settings.getDBService().createList(Kontoauszug.class).size();
    }
    catch (Throwable t)
    {
      Logger.warn("unable to count statements: " + t);
      return -1;
    }
  }
}
