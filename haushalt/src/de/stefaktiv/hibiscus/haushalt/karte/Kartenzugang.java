/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.security.Wallet;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.jameica.system.Settings;
import de.willuhn.util.ApplicationException;

/** Zugang zu einer Amazon Visa. Die E-Mail-Adresse ist die Kundenkennung des Kontos, die PIN liegt nur auf Wunsch im Wallet von Jameica. */
public final class Kartenzugang
{
  /** Eintrag "adresse": Ersatzadresse zum Testen. Ohne ihn gilt die echte von Zinia. */
  static final Settings EINSTELLUNGEN = new Settings(Kartenzugang.class);

  private Kartenzugang()
  {
  }

  /** Gleichbleibende, zufaellige Kennung dieses Rechners, damit Zinia nicht bei jedem Abruf ein neues Geraet sieht. */
  static synchronized String geraet()
  {
    String s = EINSTELLUNGEN.getString("geraet", null);
    if (s == null)
    {
      s = UUID.randomUUID().toString();
      EINSTELLUNGEN.setAttribute("geraet", s);
    }
    return s;
  }

  /** @return die gespeicherte PIN oder null. */
  public static String pin(Konto k) throws Exception
  {
    return (String) new Wallet(Kartenzugang.class).get(k.getID() + ".pin");
  }

  /** @param pin null loescht die gespeicherte PIN. */
  public static void pin(Konto k, String pin) throws Exception
  {
    new Wallet(Kartenzugang.class).set(k.getID() + ".pin", pin);
  }

  /** Die letzten 4 Ziffern der Karte oder null, wenn das Konto noch nicht eingerichtet ist. */
  public static String endziffern(Konto k) throws Exception
  {
    return EINSTELLUNGEN.getString(k.getID() + ".karte", null);
  }

  public static void endziffern(Konto k, String ziffern) throws Exception
  {
    EINSTELLUNGEN.setAttribute(k.getID() + ".karte", ziffern);
  }

  /** Meldet sich an. Eine nicht gespeicherte PIN wird erfragt, eine abgelehnte vergessen, damit der naechste Abruf den Zugang nicht sperrt. */
  public static Sitzung anmelden(Konto k) throws Exception
  {
    String pin = pin(k);
    boolean gespeichert = pin != null;
    if (!gespeichert)
    {
      pin = Application.getCallback().askPassword("Bitte die 4-stellige PIN für „" + k.getBezeichnung() + "“ eingeben (Openbank Pay, früher Zinia).");
      if (pin == null || pin.isBlank())
        throw new ApplicationException("Ohne PIN ist der Abruf nicht möglich.");
    }
    try
    {
      return new Sitzung(k.getKundennummer(), pin.trim(), Kartenzugang::code);
    }
    catch (Sitzung.Abgelehnt e)
    {
      if (gespeichert)
        pin(k, null);
      throw e;
    }
  }

  /** Fragt nach dem Code aus der SMS. */
  public static String code(String wofuer) throws ApplicationException
  {
    try
    {
      return Application.getCallback().askUser("Openbank Pay (Zinia) hat dir per SMS einen Code geschickt.\nEr ist nötig für " + wofuer + ".", "Code aus der SMS");
    }
    catch (OperationCanceledException e)
    {
      return null;
    }
    catch (Exception e)
    {
      throw new ApplicationException("Der Code aus der SMS konnte nicht abgefragt werden: " + e.getMessage(), e);
    }
  }

  public static boolean zustaendig(Konto k)
  {
    try
    {
      return k != null && KartenBackend.class.getName().equals(k.getBackendClass()) && !k.hasFlag(Konto.FLAG_DISABLED);
    }
    catch (java.rmi.RemoteException e)
    {
      return false;
    }
  }

  /** Alle Konten, die ueber diesen Zugang abgerufen werden. */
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
