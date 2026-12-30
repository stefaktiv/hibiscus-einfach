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

import java.lang.reflect.Method;
import java.util.Optional;

import de.willuhn.jameica.hbci.HBCIProperties;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * IBAN-Pruefung sowie Ermittlung von BIC und Bankname.
 *
 * Hibiscus hat die dafuer verwendete Bibliothek zwischen den Versionen gewechselt
 * (2.12: obantoo, neuer: iban-commons). Damit das Plugin mit beiden Versionen laeuft,
 * wird die Pruefung ueber {@link HBCIProperties#checkIBAN(String)} gemacht (in allen
 * Versionen vorhanden) und BIC/Bankname per Reflection ermittelt. Klappt das nicht,
 * bleiben BIC und Bankname einfach leer - die BIC ist fuer SEPA-Ueberweisungen optional.
 */
public class IbanHilfe
{
  /**
   * Ergebnis der Bankermittlung.
   */
  public static class Bank
  {
    /** BIC oder NULL. */
    public String bic  = null;
    /** Name der Bank oder NULL. */
    public String name = null;
  }

  /**
   * Prueft die IBAN.
   * @param iban die IBAN ohne Leerzeichen.
   * @return true, wenn sie gueltig ist.
   */
  public static boolean gueltig(String iban)
  {
    if (iban == null || iban.length() < 15)
      return false;
    try
    {
      HBCIProperties.checkIBAN(iban);
      return true;
    }
    catch (ApplicationException ae)
    {
      return false;
    }
    catch (Throwable t)
    {
      Logger.warn("unable to check iban: " + t);
      return false;
    }
  }

  /**
   * Ermittelt BIC und Bankname zur IBAN.
   * @param iban die IBAN ohne Leerzeichen.
   * @return Ergebnis, niemals NULL.
   */
  public static Bank bank(String iban)
  {
    Bank b = new Bank();
    if (!gueltig(iban))
      return b;

    // Variante 1: neuere Hibiscus-Versionen (iban-commons)
    try
    {
      Class<?> props  = Class.forName("de.willuhn.jameica.hbci.IbanCommonsProperties");
      Object ibanObj  = props.getMethod("getIBAN",String.class).invoke(null,iban);
      if (ibanObj != null)
      {
        Class<?> lookup = Class.forName("de.speedbanking.bankdata.BankDataLookup");
        Method byIban = null;
        for (Method m : lookup.getMethods())
        {
          if (m.getName().equals("byIban") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(ibanObj))
            byIban = m;
        }
        if (byIban != null)
        {
          Object opt = byIban.invoke(null,ibanObj);
          if (opt instanceof Optional && ((Optional<?>) opt).isPresent())
          {
            Object data = ((Optional<?>) opt).get();
            Object bic  = data.getClass().getMethod("getBic").invoke(data);
            Object name = data.getClass().getMethod("getBankName").invoke(data);
            b.bic  = bic != null ? bic.toString() : null;
            b.name = name != null ? name.toString() : null;
          }
        }
        return b;
      }
    }
    catch (ClassNotFoundException cnfe)
    {
      // Aeltere Hibiscus-Version - weiter mit Variante 2
    }
    catch (Throwable t)
    {
      Logger.debug("bank lookup (variant 1) failed: " + t);
    }

    // Variante 2: Hibiscus 2.12 (obantoo)
    try
    {
      Object ibanObj = HBCIProperties.class.getMethod("getIBAN",String.class).invoke(null,iban);
      if (ibanObj != null)
      {
        Object bic = ibanObj.getClass().getMethod("getBIC").invoke(ibanObj);
        b.bic = bic != null && bic.toString().trim().length() > 0 ? bic.toString().trim() : null;
        if (b.bic != null)
        {
          Object name = HBCIProperties.class.getMethod("getNameForBank",String.class).invoke(null,b.bic);
          b.name = name != null && name.toString().trim().length() > 0 ? name.toString().trim() : null;
        }
      }
    }
    catch (Throwable t)
    {
      Logger.debug("bank lookup (variant 2) failed: " + t);
    }
    return b;
  }

  /**
   * Liefert den Namen der Bank zu einer BLZ oder BIC (versionsunabhaengig).
   * @param blzOderBic BLZ oder BIC.
   * @return Name oder NULL.
   */
  public static String bankName(String blzOderBic)
  {
    if (blzOderBic == null || blzOderBic.trim().length() == 0)
      return null;
    String[][] varianten = {
      {"de.willuhn.jameica.hbci.util.BankNameResolver","getNameForBank"}, // neuere Hibiscus-Versionen
      {"de.willuhn.jameica.hbci.HBCIProperties","getNameForBank"}         // Hibiscus 2.12
    };
    for (String[] v : varianten)
    {
      try
      {
        Object o = Class.forName(v[0]).getMethod(v[1],String.class).invoke(null,blzOderBic.trim());
        if (o != null && o.toString().trim().length() > 0)
          return o.toString().trim();
      }
      catch (Throwable t)
      {
        // naechste Variante
      }
    }
    return null;
  }
}
