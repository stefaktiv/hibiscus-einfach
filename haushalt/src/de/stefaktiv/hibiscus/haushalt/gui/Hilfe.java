/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Locale;

import de.willuhn.jameica.gui.input.Input;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.messaging.StatusBarMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/** Kleine Helfer fuer Anzeige und Eingabe. */
final class Hilfe
{
  static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("dd.MM.uuuu");

  private Hilfe()
  {
  }

  static DecimalFormat format(String muster)
  {
    return new DecimalFormat(muster, DecimalFormatSymbols.getInstance(Locale.GERMANY));
  }

  static String menge(double d, String einheit)
  {
    return (format(Math.abs(d) < 100 ? "#,##0.0" : "#,##0").format(d) + " " + leer(einheit)).trim();
  }

  static String stand(double d)
  {
    return format("#,##0.###").format(d);
  }

  static String euro(Double d)
  {
    return d == null ? "" : format("#,##0.00").format(d) + " €";
  }

  static String leer(String s)
  {
    return s == null ? "" : s;
  }

  static String text(Input i) throws java.rmi.RemoteException
  {
    Object o = i.getValue();
    String s = o == null ? "" : o.toString().trim();
    return s.isEmpty() ? null : s;
  }

  static double zahl(Input i) throws java.rmi.RemoteException
  {
    Object o = i.getValue();
    return o instanceof Number && !Double.isNaN(((Number) o).doubleValue()) ? ((Number) o).doubleValue() : 0;
  }

  static Date date(LocalDate d)
  {
    return d == null ? null : Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
  }

  static LocalDate datum(Input i) throws Exception
  {
    Object o = i.getValue();
    if (!(o instanceof Date))
      throw new ApplicationException("Bitte ein gültiges Datum eingeben.");
    return new Date(((Date) o).getTime()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
  }

  static void meldung(String text)
  {
    Application.getMessagingFactory().sendMessage(new StatusBarMessage(text, StatusBarMessage.TYPE_SUCCESS));
  }

  static boolean fragen(String frage)
  {
    try
    {
      return Application.getCallback().askUser(frage, false);
    }
    catch (OperationCanceledException e)
    {
      return false;
    }
    catch (Exception e)
    {
      Logger.error("Rueckfrage fehlgeschlagen", e);
      return false;
    }
  }

  /** Schaltet das Sortieren per Klick ab. Die Methode gibt es erst nach Jameica 2.12. */
  static void festeReihenfolge(TablePart t)
  {
    try
    {
      TablePart.class.getMethod("setSortable", boolean.class).invoke(t, false);
    }
    catch (ReflectiveOperationException e)
    {
      Logger.debug("Haushalt: Sortieren laesst sich in dieser Version nicht abschalten");
    }
  }

  interface Arbeit
  {
    void tun() throws Exception;
  }

  /** Fuehrt eine Aktion aus und zeigt Fehler verstaendlich an. */
  static void ausfuehren(Arbeit a) throws ApplicationException
  {
    try
    {
      a.tun();
    }
    catch (ApplicationException | OperationCanceledException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Fehler", e);
      throw new ApplicationException("Das hat nicht geklappt: " + e.getMessage(), e);
    }
  }
}
