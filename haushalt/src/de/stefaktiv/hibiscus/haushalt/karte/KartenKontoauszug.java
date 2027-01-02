/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.WisoUebernahme;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.SynchronizeOptions;
import de.willuhn.jameica.hbci.messaging.ImportMessage;
import de.willuhn.jameica.hbci.messaging.ObjectChangedMessage;
import de.willuhn.jameica.hbci.messaging.ObjectDeletedMessage;
import de.willuhn.jameica.hbci.messaging.SaldoMessage;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Protokoll;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJobKontoauszug;
import de.willuhn.jameica.system.Application;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/** Holt Stand und Umsaetze einer Amazon Visa. */
public class KartenKontoauszug extends SynchronizeJobKontoauszug
{
  /** So weit vor dem letzten Abruf wird noch einmal gesucht. Manche Zahlung wird erst spaeter gebucht, behaelt aber ihr Datum. */
  private static final int UEBERLAPPUNG = 30;

  void ausfuehren(ProgressMonitor m, List<String> warnungen, Runnable abbruch) throws Exception
  {
    Konto k = getKonto();
    String ziffern = Kartenzugang.endziffern(k);
    if (ziffern == null)
      throw new ApplicationException("Für „" + k.getBezeichnung() + "“ ist noch keine Karte ausgewählt. Hole das unter „Amazon Visa einrichten“ nach.");
    SynchronizeOptions o = new SynchronizeOptions(k);
    boolean umsaetze = Boolean.TRUE.equals(getContext(CTX_FORCE_UMSATZ)) || o.getSyncKontoauszuege();
    LocalDate von = von(k);
    try
    {
      Karte karte;
      List<Kartenumsatz> geliefert = null;
      m.log("  Anmelden bei Openbank Pay (Zinia)");
      try (Sitzung s = Kartenzugang.anmelden(k))
      {
        karte = s.karten().stream().filter(x -> x.endziffern.equals(ziffern)).findFirst().orElseThrow(() -> new ApplicationException(
            "Die Karte mit den Endziffern " + ziffern + " gibt es in diesem Zugang nicht. Hast du eine neue bekommen, wähle sie unter „Amazon Visa einrichten“ aus."));
        if (umsaetze)
        {
          m.log("  Suche Umsätze ab " + String.format("%1$td.%1$tm.%1$tY", von));
          geliefert = s.umsaetze(karte, von, abbruch);
        }
      }
      if (geliefert != null)
        speichern(k, karte, geliefert, von, m, warnungen);
      else
      {
        k.setSaldo(karte.stand / 100.0);
        k.store();
      }
      Application.getMessagingFactory().sendMessage(new SaldoMessage(k));
      m.log("  Stand: " + euro(karte.stand));
      k.addToProtokoll("Saldo und Umsätze der Amazon Visa abgerufen", Protokoll.TYP_SUCCESS);
    }
    catch (ApplicationException e)
    {
      k.addToProtokoll("Abruf der Amazon Visa fehlgeschlagen: " + e.getMessage(), Protokoll.TYP_ERROR);
      throw e;
    }
  }

  private static String euro(long cent)
  {
    return String.format(Locale.GERMANY, "%,.2f EUR", cent / 100.0);
  }

  private static LocalDate tag(java.util.Date d)
  {
    return d == null ? null : new Date(d.getTime()).toLocalDate();
  }

  private static void speichern(Konto k, Karte karte, List<Kartenumsatz> geliefert, LocalDate von, ProgressMonitor m, List<String> warnungen) throws Exception
  {
    Map<Kartenabgleich.Vorhanden, Umsatz> da = new IdentityHashMap<>();
    List<Kartenabgleich.Vorhanden> vorhanden = new ArrayList<>();
    for (DBIterator<?> i = k.getUmsaetze(Date.valueOf(von.minusDays(10)), null); i.hasNext();)
    {
      Umsatz u = (Umsatz) i.next();
      Kartenabgleich.Vorhanden v = new Kartenabgleich.Vorhanden(tag(u.getDatum()), tag(u.getValuta()), Math.round(u.getBetrag() * 100), u.getTransactionId(),
          u.hasFlag(Umsatz.FLAG_NOTBOOKED));
      vorhanden.add(v);
      da.put(v, u);
    }
    Kartenabgleich a = new Kartenabgleich(geliefert, vorhanden, von);
    long erwartet = Math.round(k.getSaldo() * 100) + a.summe();
    if (!erster(k) && erwartet != karte.stand)
      warnungen.add("Der Stand von Zinia passt nicht zu den Umsätzen: erwartet " + euro(erwartet) + ", gemeldet " + euro(karte.stand)
          + ". Vielleicht liefert Zinia eine Bewegung nicht mit.");

    List<Umsatz> neu = new ArrayList<>();
    List<Umsatz> geaendert = new ArrayList<>();
    for (Kartenumsatz z : a.neu)
    {
      Umsatz u = (Umsatz) Settings.getDBService().createObject(Umsatz.class, null);
      u.setKonto(k);
      u.setTransactionId(z.id);
      fuellen(u, z);
      neu.add(u);
    }
    List<Umsatz> gebucht = new ArrayList<>();
    for (Map.Entry<Kartenabgleich.Vorhanden, Kartenumsatz> e : a.aendern.entrySet())
    {
      Umsatz u = da.get(e.getKey());
      Kartenumsatz z = e.getValue();
      if (z.vorgemerkt && e.getKey().cent == z.cent)
        continue;
      fuellen(u, z);
      (z.vorgemerkt ? geaendert : gebucht).add(u);
    }

    // Alles oder nichts
    Map<Umsatz, String> weg = new IdentityHashMap<>();
    k.transactionBegin();
    try
    {
      for (Umsatz u : geaendert)
        u.store();
      for (Umsatz u : gebucht)
        u.store();
      for (Umsatz u : neu)
        u.store();
      for (Kartenabgleich.Vorhanden v : a.weg)
      {
        Umsatz u = da.get(v);
        weg.put(u, u.getID());
        u.delete();
      }
      WisoUebernahme.salden(k, karte.stand, von);
      k.setSaldo(karte.stand / 100.0);
      k.store();
      k.transactionCommit();
    }
    catch (Exception e)
    {
      k.transactionRollback();
      throw e;
    }
    Kartenzugang.EINSTELLUNGEN.setAttribute(k.getID() + ".abgerufen", LocalDate.now().toString());
    // Was jetzt gebucht ist, war als Vormerkung fuer Regeln und Budgets noch nicht da
    gebucht.addAll(neu);
    for (Umsatz u : gebucht)
      Application.getMessagingFactory().sendMessage(new ImportMessage(u));
    for (Umsatz u : geaendert)
      Application.getMessagingFactory().sendMessage(new ObjectChangedMessage(u));
    for (Map.Entry<Umsatz, String> e : weg.entrySet())
      Application.getMessagingFactory().sendMessage(new ObjectDeletedMessage(e.getKey(), e.getValue()));
    long vorgemerkt = geliefert.stream().filter(z -> z.vorgemerkt).count();
    m.log("  " + neu.size() + " neue Umsätze" + (vorgemerkt == 0 ? "" : ", " + vorgemerkt + " vorgemerkt") + (a.weg.isEmpty() ? "" : ", "
        + a.weg.size() + " Vormerkungen entfallen"));
  }

  private static void fuellen(Umsatz u, Kartenumsatz z) throws Exception
  {
    u.setDatum(Date.valueOf(z.datum));
    u.setValuta(Date.valueOf(z.valuta));
    u.setBetrag(z.cent / 100.0);
    u.setSaldo(0);
    u.setFlags(z.vorgemerkt ? u.getFlags() | Umsatz.FLAG_NOTBOOKED : u.getFlags() & ~Umsatz.FLAG_NOTBOOKED);
    String name = Datenbank.sauber(z.haendler).trim();
    u.setGegenkontoName(name.length() > 255 ? name.substring(0, 255) : name);
    u.setArt(z.art());
    String zweck = Datenbank.sauber(z.zweck()).trim();
    u.setZweck("");
    VerwendungszweckUtil.applyCamt(u, List.of(zweck.isEmpty() ? z.art() : zweck));
  }

  /** Der eigene Merker, weil ein aus WISO eingelesenes Konto schon ein Saldo-Datum hat. "Saldo und Datum zuruecksetzen" gilt trotzdem. */
  private static boolean erster(Konto k) throws Exception
  {
    return Kartenzugang.EINSTELLUNGEN.getString(k.getID() + ".abgerufen", null) == null || k.getSaldoDatum() == null;
  }

  private static LocalDate von(Konto k) throws Exception
  {
    LocalDate beginn = beginn(k);
    if (erster(k))
      return beginn;
    LocalDate von = LocalDate.parse(Kartenzugang.EINSTELLUNGEN.getString(k.getID() + ".abgerufen", null)).minusDays(UEBERLAPPUNG);
    return von.isBefore(beginn) ? beginn : von;
  }

  /** Erster Tag, ab dem der Benutzer Umsaetze haben moechte. */
  public static LocalDate beginn(Konto k) throws Exception
  {
    String s = Kartenzugang.EINSTELLUNGEN.getString(k.getID() + ".beginn", null);
    return s == null ? vorschlag() : LocalDate.parse(s);
  }

  /** So weit zurueck geht es ohne Code aus einer SMS. */
  public static LocalDate vorschlag()
  {
    return LocalDate.now().minusDays(Sitzung.TAGE_OHNE_CODE - 1);
  }

  public static void beginn(Konto k, LocalDate d) throws Exception
  {
    // Ein frueherer Beginn soll die aelteren Umsaetze auch nachholen
    if (d.isBefore(beginn(k)))
      Kartenzugang.EINSTELLUNGEN.setAttribute(k.getID() + ".abgerufen", (String) null);
    Kartenzugang.EINSTELLUNGEN.setAttribute(k.getID() + ".beginn", d.toString());
  }
}
