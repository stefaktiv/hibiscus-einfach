/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import java.util.ArrayList;
import java.util.List;

import de.willuhn.annotation.Lifecycle;
import de.willuhn.annotation.Lifecycle.Type;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.synchronize.AbstractSynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/** Zugangsweg "PayPal" neben FinTS. Gilt nur fuer Konten, bei denen er eingestellt ist. */
@Lifecycle(Type.CONTEXT)
public class PaypalBackend extends AbstractSynchronizeBackend<PaypalAnbieter>
{
  @Override
  public String getName()
  {
    return "PayPal (Haushalt)";
  }

  @Override
  protected Class<PaypalAnbieter> getJobProviderInterface()
  {
    return PaypalAnbieter.class;
  }

  @Override
  protected JobGroup createJobGroup(Konto k)
  {
    return new Gruppe(k);
  }

  @Override
  public List<Konto> getSynchronizeKonten(Konto k)
  {
    List<Konto> l = new ArrayList<>(super.getSynchronizeKonten(k));
    l.removeIf(x -> !Zugang.zustaendig(x));
    return l;
  }

  @Override
  public boolean supports(Class<? extends SynchronizeJob> typ, Konto k)
  {
    return Zugang.zustaendig(k) && super.supports(typ, k);
  }

  protected class Gruppe extends JobGroup
  {
    protected Gruppe(Konto k)
    {
      super(k);
    }

    @Override
    protected void sync() throws Exception
    {
      ProgressMonitor m = worker.getMonitor();
      m.log(" ");
      m.log("Synchronisiere Konto: " + getKonto().getLongName());
      for (SynchronizeJob j : jobs)
      {
        checkInterrupted();
        if (!(j instanceof PaypalKontoauszug))
          throw new ApplicationException("Diesen Auftrag gibt es bei PayPal nicht: " + j.getName());
        ((PaypalKontoauszug) j).ausfuehren(m, getCurrentSession().getWarnings(), () -> checkInterrupted());
        m.addPercentComplete(Math.max(1, 100 / Math.max(1, worker.getSynchronization().size())));
      }
    }
  }
}
