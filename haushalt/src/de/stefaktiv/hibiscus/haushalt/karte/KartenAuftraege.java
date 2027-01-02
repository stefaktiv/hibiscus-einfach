/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.util.ArrayList;
import java.util.List;

import de.willuhn.annotation.Lifecycle;
import de.willuhn.annotation.Lifecycle.Type;
import de.willuhn.jameica.hbci.SynchronizeOptions;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;
import de.willuhn.logging.Logger;

/** Meldet den Abruf von Umsaetzen und Saldo fuer alle Karten an. */
@Lifecycle(Type.CONTEXT)
public class KartenAuftraege implements KartenAnbieter
{
  @Override
  public List<SynchronizeJob> getSynchronizeJobs(Konto k)
  {
    List<SynchronizeJob> l = new ArrayList<>();
    try
    {
      SynchronizeOptions o = Kartenzugang.zustaendig(k) ? new SynchronizeOptions(k) : null;
      if (o != null && (o.getSyncSaldo() || o.getSyncKontoauszuege()))
      {
        KartenKontoauszug j = new KartenKontoauszug();
        j.setKonto(k);
        j.setContext(SynchronizeJob.CTX_ENTITY, k);
        l.add(j);
      }
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Konto der Amazon Visa nicht lesbar", e);
    }
    return l;
  }

  @Override
  public boolean supports(Class<? extends SynchronizeJob> typ, Konto k)
  {
    return Kartenzugang.zustaendig(k);
  }

  @Override
  public List<Class<? extends SynchronizeJob>> getJobTypes()
  {
    return List.of(KartenKontoauszug.class);
  }

  @Override
  public int compareTo(Object o)
  {
    return 1;
  }
}
