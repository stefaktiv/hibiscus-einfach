/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import java.util.ArrayList;
import java.util.List;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.security.Wallet;
import de.willuhn.jameica.system.Settings;
import de.willuhn.util.ApplicationException;

/** Zugangsdaten eines PayPal-Kontos. Sie liegen verschluesselt im Wallet von Jameica, nicht in der Datenbank. */
public class Zugang
{
  /** Ersatzadresse zum Testen. Ohne diesen Eintrag gilt die echte von PayPal. */
  static final Settings EINSTELLUNGEN = new Settings(Zugang.class);

  public final String benutzer;
  public final String passwort;
  public final String signatur;

  public Zugang(String benutzer, String passwort, String signatur) throws ApplicationException
  {
    if (benutzer == null || passwort == null || signatur == null)
      throw new ApplicationException("Bitte API-Benutzername, API-Passwort und Signatur eingeben.");
    this.benutzer = benutzer.trim();
    this.passwort = passwort.trim();
    this.signatur = signatur.trim();
  }

  private static Wallet wallet() throws Exception
  {
    return new Wallet(Zugang.class);
  }

  /** @return die gespeicherten Daten oder null. */
  public static Zugang lesen(Konto k) throws Exception
  {
    Wallet w = wallet();
    String id = k.getID() + ".";
    Object b = w.get(id + "benutzer");
    return b == null ? null : new Zugang((String) b, (String) w.get(id + "passwort"), (String) w.get(id + "signatur"));
  }

  public void speichern(Konto k) throws Exception
  {
    Wallet w = wallet();
    String id = k.getID() + ".";
    w.set(id + "benutzer", benutzer);
    w.set(id + "passwort", passwort);
    w.set(id + "signatur", signatur);
  }

  public static void loeschen(Konto k) throws Exception
  {
    wallet().deleteAll(k.getID() + ".");
  }

  public static boolean zustaendig(Konto k)
  {
    try
    {
      return k != null && PaypalBackend.class.getName().equals(k.getBackendClass()) && !k.hasFlag(Konto.FLAG_DISABLED);
    }
    catch (java.rmi.RemoteException e)
    {
      return false;
    }
  }

  /** Alle Konten, die ueber PayPal abgerufen werden. */
  public static List<Konto> konten() throws Exception
  {
    List<Konto> l = new ArrayList<>();
    DBIterator<?> i = de.willuhn.jameica.hbci.Settings.getDBService().createList(Konto.class);
    while (i.hasNext())
    {
      Konto k = (Konto) i.next();
      if (zustaendig(k))
        l.add(k);
    }
    return l;
  }
}
