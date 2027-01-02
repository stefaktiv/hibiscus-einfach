/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.datasource.rmi.DBService;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.SynchronizeOptions;
import de.willuhn.jameica.hbci.messaging.ImportMessage;
import de.willuhn.jameica.hbci.messaging.SaldoMessage;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Protokoll;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJobKontoauszug;
import de.willuhn.jameica.system.Application;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/** Holt Saldo und Umsaetze eines PayPal-Kontos. */
public class PaypalKontoauszug extends SynchronizeJobKontoauszug
{
  /** So weit vor dem letzten Abruf wird noch einmal gesucht. Manche Zahlung wird erst spaeter gebucht, behaelt aber ihr Datum. */
  private static final int UEBERLAPPUNG = 30;
  private static final int EINZELHEITEN = 500;
  private static final int GLEICHZEITIG = 4;

  void ausfuehren(ProgressMonitor m, List<String> warnungen, Runnable abbruch) throws Exception
  {
    Konto k = getKonto();
    Zugang z = Zugang.lesen(k);
    if (z == null)
      throw new ApplicationException("Für das PayPal-Konto fehlen die Zugangsdaten. Trage sie unter „PayPal einrichten“ ein.");
    SynchronizeOptions o = new SynchronizeOptions(k);
    boolean umsaetze = Boolean.TRUE.equals(getContext(CTX_FORCE_UMSATZ)) || o.getSyncKontoauszuege();
    try
    {
      Klient klient = new Klient(z);
      Long stand = klient.stand(k.getWaehrung());
      if (umsaetze)
        umsaetze(k, klient, stand, m, warnungen, abbruch);
      else if (stand != null)
        saldo(k, stand);
      if (stand != null)
        m.log("  Stand: " + euro(stand, k));
      k.addToProtokoll("Saldo und Umsätze von PayPal abgerufen", Protokoll.TYP_SUCCESS);
    }
    catch (ApplicationException e)
    {
      k.addToProtokoll("Abruf bei PayPal fehlgeschlagen: " + e.getMessage(), Protokoll.TYP_ERROR);
      throw e;
    }
  }

  private static void saldo(Konto k, long cent) throws Exception
  {
    k.setSaldo(cent / 100.0);
    k.store();
    Application.getMessagingFactory().sendMessage(new SaldoMessage(k));
  }

  private static String euro(long cent, Konto k) throws Exception
  {
    return String.format(java.util.Locale.GERMANY, "%,.2f %s", cent / 100.0, k.getWaehrung());
  }

  private void umsaetze(Konto k, Klient klient, Long stand, ProgressMonitor m, List<String> warnungen, Runnable abbruch) throws Exception
  {
    // Der eigene Merker, weil ein aus WISO eingelesenes Konto schon ein Saldo-Datum hat. "Saldo und Datum zuruecksetzen" gilt trotzdem
    String zuletzt = Zugang.EINSTELLUNGEN.getString(k.getID() + ".abgerufen", null);
    boolean erster = zuletzt == null || k.getSaldoDatum() == null;
    LocalDate von = erster ? beginn(k) : LocalDate.parse(zuletzt).minusDays(UEBERLAPPUNG);
    if (von.isBefore(beginn(k)))
      von = beginn(k);
    m.log("  Suche Zahlungen ab " + String.format("%1$td.%1$tm.%1$tY", von));
    Instant ab = von.atStartOfDay(ZoneId.systemDefault()).toInstant();
    List<Nvp.Zahlung> gebucht = Abgleich.gebucht(klient.suchen(ab), k.getWaehrung());
    abbruch.run();

    List<Abgleich.Umsatz> da = new ArrayList<>();
    DBIterator<?> i = k.getUmsaetze(Date.valueOf(von.minusDays(3)), null);
    while (i.hasNext())
    {
      Umsatz u = (Umsatz) i.next();
      if (!u.hasFlag(Umsatz.FLAG_NOTBOOKED))
        da.add(new Abgleich.Umsatz(new Date(u.getDatum().getTime()).toLocalDate(), Math.round(u.getBetrag() * 100), u.getTransactionId()));
    }
    Set<Nvp.Zahlung> neu = new HashSet<>(Abgleich.neue(gebucht, da));
    long summe = neu.stream().mapToLong(z -> z.cent).sum();
    long vorher = Math.round(k.getSaldo() * 100);
    // Ohne Auskunft von PayPal gilt der bisherige Stand plus die neuen Zahlungen
    long jetzt = stand != null ? stand : vorher + summe;
    if (stand == null)
      warnungen.add("PayPal nennt für dieses Konto keinen Stand. Er ist aus den Zahlungen gerechnet.");
    else if (!erster && vorher + summe != stand)
      warnungen.add("Der Stand von PayPal passt nicht zu den Umsätzen: erwartet " + euro(vorher + summe, k) + ", gemeldet " + euro(stand, k)
          + ". Vielleicht liefert PayPal eine Bewegung nicht mit, oder ein Betrag ist vorübergehend gesperrt.");

    long[] staende = Abgleich.staende(gebucht, jetzt);
    DBService db = Settings.getDBService();
    List<Umsatz> angelegt = new ArrayList<>();
    if (neu.size() > EINZELHEITEN)
      m.log("  Artikel und Betreff kommen nur bei den letzten " + EINZELHEITEN + " Zahlungen mit.");
    m.log("  " + neu.size() + " neue Zahlungen gefunden");
    Map<Nvp.Zahlung, List<String>> texte = einzelheiten(klient, gebucht.stream().filter(neu::contains).toList(), m, abbruch);
    for (int n = 0; n < gebucht.size(); n++)
    {
      Nvp.Zahlung z = gebucht.get(n);
      if (!neu.contains(z))
        continue;
      Umsatz u = (Umsatz) db.createObject(Umsatz.class, null);
      u.setKonto(k);
      u.setDatum(Date.valueOf(Abgleich.tag(z.zeit)));
      u.setValuta(Date.valueOf(Abgleich.tag(z.zeit)));
      u.setBetrag(z.cent / 100.0);
      u.setSaldo(staende[n] / 100.0);
      Nvp.Zahlung quelle = z.fremd == null ? z : z.fremd;
      String name = Datenbank.sauber(quelle.name).trim();
      u.setGegenkontoName(kurz(name.isEmpty() ? "PayPal" : name, 255));
      u.setArt(z.art());
      u.setTransactionId(z.id.isEmpty() ? null : z.id);
      List<String> zweck = new ArrayList<>();
      for (String s : texte.getOrDefault(z, List.of()))
        if (!Datenbank.sauber(s).isBlank())
          zweck.add(Datenbank.sauber(s).trim());
      if (zweck.isEmpty())
        zweck.add(z.art());
      if (z.fremd != null)
        zweck.add(String.format(java.util.Locale.GERMANY, "%,.2f %s", Math.abs(z.fremd.cent) / 100.0, z.fremd.waehrung));
      if (z.gebuehr != 0)
        zweck.add("Gebühr " + euro(Math.abs(z.gebuehr), k));
      if (!quelle.email.isEmpty())
        zweck.add(quelle.email);
      u.setZweck("");
      VerwendungszweckUtil.applyCamt(u, List.of(String.join(", ", zweck)));
      angelegt.add(u);
    }
    // Erst wenn alles da ist, wird gespeichert, und zwar alles oder nichts
    k.transactionBegin();
    try
    {
      for (Umsatz u : angelegt)
        u.store();
      k.setSaldo(jetzt / 100.0);
      k.store();
      k.transactionCommit();
    }
    catch (Exception e)
    {
      k.transactionRollback();
      throw e;
    }
    Zugang.EINSTELLUNGEN.setAttribute(k.getID() + ".abgerufen", LocalDate.now().toString());
    for (Umsatz u : angelegt)
      Application.getMessagingFactory().sendMessage(new ImportMessage(u));
    Application.getMessagingFactory().sendMessage(new SaldoMessage(k));
    m.log("  " + angelegt.size() + " neue Umsätze, " + (gebucht.size() - angelegt.size()) + " waren schon da");
  }

  /** Artikel und Betreff der juengsten Zahlungen. PayPal beantwortet jede einzeln, deshalb mehrere gleichzeitig. */
  private static Map<Nvp.Zahlung, List<String>> einzelheiten(Klient klient, List<Nvp.Zahlung> neu, ProgressMonitor m, Runnable abbruch) throws Exception
  {
    List<Nvp.Zahlung> l = neu.subList(Math.max(0, neu.size() - EINZELHEITEN), neu.size());
    Map<Nvp.Zahlung, List<String>> texte = new HashMap<>();
    ExecutorService dienst = Executors.newFixedThreadPool(GLEICHZEITIG);
    try
    {
      Map<Nvp.Zahlung, Future<List<String>>> offen = new LinkedHashMap<>();
      for (Nvp.Zahlung z : l)
        offen.put(z, dienst.submit(() -> klient.zweck(z.fremd == null ? z : z.fremd)));
      for (Map.Entry<Nvp.Zahlung, Future<List<String>>> e : offen.entrySet())
      {
        abbruch.run();
        texte.put(e.getKey(), e.getValue().get());
        if (texte.size() % 50 == 0)
          m.log("  Artikel und Betreff: " + texte.size() + " von " + l.size());
      }
      return texte;
    }
    finally
    {
      dienst.shutdownNow();
    }
  }

  private static String kurz(String s, int laenge)
  {
    return s.length() <= laenge ? s : s.substring(0, laenge);
  }

  /** Erster Tag, ab dem der Benutzer Umsaetze haben moechte. */
  public static LocalDate beginn(Konto k) throws Exception
  {
    String s = Zugang.EINSTELLUNGEN.getString(k.getID() + ".beginn", null);
    return s == null ? LocalDate.now().minusYears(1) : LocalDate.parse(s);
  }

  public static void beginn(Konto k, LocalDate d) throws Exception
  {
    // Ein frueherer Beginn soll die aelteren Zahlungen auch nachholen
    if (d.isBefore(beginn(k)))
      Zugang.EINSTELLUNGEN.setAttribute(k.getID() + ".abgerufen", (String) null);
    Zugang.EINSTELLUNGEN.setAttribute(k.getID() + ".beginn", d.toString());
  }
}
