/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.rmi.RemoteException;
import java.sql.Date;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.rechnung.Qif;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoAbgleich;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoAbgleich.Status;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.datasource.rmi.DBService;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/**
 * Legt Umsaetze und Kategorien aus WISO in Hibiscus an. Das laeuft ueber die Objekte von Hibiscus,
 * so wie beim eingebauten Import, und in einer Transaktion: entweder alles oder nichts.
 */
public final class WisoUebernahme
{
  /** Trennt die Namen im Schluessel. Ein Schraegstrich kommt in den Namen selbst vor. */
  private static final String TRENNER = "\n";

  private final DBService db;
  private final Map<String, UmsatzTyp> kategorien = new HashMap<>();
  private int neueKategorien = 0;
  private int umsaetze = 0;

  private WisoUebernahme() throws RemoteException
  {
    db = Settings.getDBService();
    DBIterator<?> i = db.createList(UmsatzTyp.class);
    while (i.hasNext())
    {
      UmsatzTyp t = (UmsatzTyp) i.next();
      StringBuilder pfad = new StringBuilder(t.getName());
      for (UmsatzTyp p = (UmsatzTyp) t.getParent(); p != null; p = (UmsatzTyp) p.getParent())
        pfad.insert(0, p.getName() + TRENNER);
      kategorien.putIfAbsent(schluessel(pfad.toString()), t);
    }
  }

  /** Alle Kategorien, die es in Hibiscus schon gibt. */
  public static List<List<String>> vorhandene() throws ApplicationException
  {
    try
    {
      List<List<String>> l = new java.util.ArrayList<>();
      for (UmsatzTyp t : new WisoUebernahme().kategorien.values())
      {
        java.util.LinkedList<String> pfad = new java.util.LinkedList<>();
        for (UmsatzTyp p = t; p != null; p = (UmsatzTyp) p.getParent())
          pfad.addFirst(p.getName());
        l.add(pfad);
      }
      return l;
    }
    catch (RemoteException e)
    {
      throw new ApplicationException("Die Kategorien konnten nicht gelesen werden: " + e.getMessage(), e);
    }
  }

  /** Kategorien, die beim Uebernehmen neu entstehen. */
  public static int neueKategorien(WisoAbgleich a) throws ApplicationException
  {
    try
    {
      WisoUebernahme w = new WisoUebernahme();
      java.util.Set<String> neu = new java.util.HashSet<>();
      for (WisoAbgleich.Eintrag e : a.eintraege)
        if (e.status == Status.NEU || e.status == Status.KATEGORIE || e.status == Status.AUFTEILEN)
          for (Qif.Satz s : e.satz.einzeln())
            for (int i = 1; i <= s.kategorie.size(); ++i)
            {
              String k = schluessel(String.join(TRENNER, s.kategorie.subList(0, i)));
              if (!w.kategorien.containsKey(k))
                neu.add(k);
            }
      return neu.size();
    }
    catch (RemoteException e)
    {
      throw new ApplicationException("Die Kategorien konnten nicht gelesen werden: " + e.getMessage(), e);
    }
  }

  /** @return Meldung fuer den Benutzer. */
  public static String ausfuehren(Konto konto, WisoAbgleich a, ProgressMonitor m) throws ApplicationException
  {
    try
    {
      Map<Integer, List<Teil>> teile = new HashMap<>();
      konto.transactionBegin();
      try
      {
        WisoUebernahme w = new WisoUebernahme();
        int kategorisiert = 0;
        int fertig = 0;
        for (WisoAbgleich.Eintrag e : a.eintraege)
        {
          if (e.status == Status.NEU)
            w.anlegen(konto, a, e);
          else if (e.status == Status.KATEGORIE)
          {
            Umsatz u = (Umsatz) w.db.createObject(Umsatz.class, Integer.toString(e.umsatz.id));
            u.setUmsatzTyp(w.kategorie(e.satz.kategorie));
            u.store();
            kategorisiert++;
          }
          else if (e.status == Status.AUFTEILEN)
          {
            List<Teil> l = new ArrayList<>();
            for (Qif.Satz s : e.satz.teile)
              l.add(new Teil(s.cent, s.kategorie.isEmpty() ? null : w.kategorie(s.kategorie).getID(), kurz(s.eigeneNotiz, 1000)));
            teile.put(e.umsatz.id, l);
          }
          if (++fertig % 50 == 0)
            m.setPercentComplete((int) (100L * fertig / a.eintraege.size()));
        }
        if (a.endstand != null)
          salden(konto, a.endstand, null);
        // Eigene Verbindung, deshalb unmittelbar vor dem Abschluss
        Datenbank.aufteilen(teile);
        konto.transactionCommit();
        return w.umsaetze + " Umsätze eingefügt, " + kategorisiert + " Kategorien ergänzt, " + teile.size() + " Umsätze aufgeteilt, " + w.neueKategorien + " Kategorien neu angelegt";
      }
      catch (Exception e)
      {
        konto.transactionRollback();
        teile.replaceAll((id, l) -> List.of());
        Datenbank.aufteilen(teile);
        throw e;
      }
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Uebernahme aus WISO fehlgeschlagen", e);
      throw new ApplicationException("Es wurde nichts übernommen: " + e.getMessage(), e);
    }
  }

  /**
   * PayPal und Amazon Visa nennen nur den heutigen Stand. Mit den neuen Umsaetzen aendert sich deshalb auch der Stand der vorhandenen.
   *
   * @param ab frueheste Buchung, deren Stand gerechnet wird, oder null fuer alle.
   */
  public static void salden(Konto konto, long stand, java.time.LocalDate ab) throws Exception
  {
    List<Umsatz> l = new ArrayList<>();
    for (DBIterator<?> i = konto.getUmsaetze(); i.hasNext();)
    {
      Umsatz u = (Umsatz) i.next();
      if (!u.hasFlag(Umsatz.FLAG_NOTBOOKED))
        l.add(u);
    }
    Map<Umsatz, long[]> ort = new java.util.IdentityHashMap<>();
    for (Umsatz u : l)
      ort.put(u, new long[] { u.getDatum().getTime(), Long.parseLong(u.getID()) });
    l.sort((x, y) -> java.util.Arrays.compare(ort.get(y), ort.get(x)));
    for (Umsatz u : l)
    {
      if (ab != null && u.getDatum().before(Date.valueOf(ab)))
        break;
      if (Math.round(u.getSaldo() * 100) != stand)
      {
        u.setSaldo(stand / 100.0);
        u.store();
      }
      stand -= Math.round(u.getBetrag() * 100);
    }
  }

  private void anlegen(Konto konto, WisoAbgleich a, WisoAbgleich.Eintrag e) throws Exception
  {
    List<Qif.Satz> teile = e.satz.einzeln();
    for (int i = 0; i < teile.size(); ++i)
    {
      Qif.Satz s = teile.get(i);
      Umsatz u = (Umsatz) db.createObject(Umsatz.class, null);
      u.setKonto(konto);
      u.setDatum(Date.valueOf(s.datum));
      u.setValuta(Date.valueOf(s.valuta == null ? s.datum : s.valuta));
      u.setBetrag(s.cent / 100.0);
      u.setSaldo(a.staende(e)[i]);
      u.setGegenkontoName(kurz(Datenbank.sauber(s.name), 255));
      u.setGegenkontoName2(Datenbank.sauber(s.name2));
      u.setGegenkontoNummer(s.iban);
      u.setGegenkontoBLZ(s.bic);
      u.setArt(kurz(Datenbank.sauber(s.art), 500));
      u.setCreditorId(s.glaeubiger);
      u.setMandateId(s.mandat);
      u.setEndToEndId(s.referenz);
      u.setCustomerRef(s.kundenreferenz);
      u.setKommentar(Datenbank.sauber(s.notiz));
      u.setTransactionId(e.satz.code);
      u.setZweck("");
      VerwendungszweckUtil.applyCamt(u, java.util.Arrays.asList(Datenbank.sauber(s.zweck)));
      if (!s.kategorie.isEmpty())
        u.setUmsatzTyp(kategorie(s.kategorie));
      u.store();
      umsaetze++;
    }
  }

  private static String kurz(String s, int laenge)
  {
    return s == null || s.length() <= laenge ? s : s.substring(0, laenge);
  }

  private static String schluessel(String pfad)
  {
    return pfad.toLowerCase(Locale.GERMAN);
  }

  private UmsatzTyp kategorie(List<String> pfad) throws Exception
  {
    UmsatzTyp t = null;
    for (int i = 1; i <= pfad.size(); ++i)
    {
      String k = schluessel(String.join(TRENNER, pfad.subList(0, i)));
      UmsatzTyp x = kategorien.get(k);
      if (x == null)
      {
        x = (UmsatzTyp) db.createObject(UmsatzTyp.class, null);
        x.setName(kurz(Datenbank.sauber(pfad.get(i - 1)), 255));
        x.setTyp(UmsatzTyp.TYP_EGAL);
        if (t != null)
          x.setParent(t);
        x.store();
        kategorien.put(k, x);
        neueKategorien++;
      }
      t = x;
    }
    return t;
  }
}
