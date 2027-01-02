/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.rmi.RemoteException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.stefaktiv.hibiscus.haushalt.daten.Verknuepfungen;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich;
import de.stefaktiv.hibiscus.haushalt.rechnung.Erkennung;
import de.willuhn.datasource.rmi.ObjectNotFoundException;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.util.ApplicationException;

/** Alle regelmaessigen Zahlungen mit den dazu passenden Buchungen. */
final class Zahlungen
{
  /** Drei Jahre, damit auch jaehrliche Zahlungen erkannt werden. */
  private static final int MONATE = 38;

  final LocalDate heute = LocalDate.now();
  final List<Posten> alle;
  final Abgleich abgleich;
  private final List<Buchung> buchungen;

  Zahlungen() throws ApplicationException
  {
    alle = Datenbank.posten();
    buchungen = Datenbank.buchungen(heute.minusMonths(MONATE).withDayOfMonth(1));
    abgleich = new Abgleich(alle, buchungen, Datenbank.vonHand(), Datenbank.kontostand(), heute);
  }

  List<Posten> sichtbare()
  {
    return alle.stream().filter(p -> !p.ausgeblendet).collect(Collectors.toList());
  }

  List<Posten> ausgeblendete()
  {
    return alle.stream().filter(p -> p.ausgeblendet).collect(Collectors.toList());
  }

  List<Erkennung.Vorschlag> vorschlaege() throws ApplicationException
  {
    Set<Integer> still;
    try
    {
      still = Verknuepfungen.lesen().still;
    }
    catch (ApplicationException e)
    {
      throw e;
    }
    catch (Exception e)
    {
      throw new ApplicationException("Die Verknüpfungen konnten nicht gelesen werden: " + e.getMessage(), e);
    }
    List<Buchung> frei = new ArrayList<>();
    LocalDate stand = null;
    for (Buchung b : buchungen)
    {
      if (stand == null || b.datum.isAfter(stand))
        stand = b.datum;
      if (!abgleich.vergeben(b) && !still.contains(b.id))
        frei.add(b);
    }
    return frei.isEmpty() ? List.of() : Erkennung.suchen(frei, Datenbank.eigeneIbans(), stand);
  }

  /** Umsatz in Hibiscus oder null, wenn er inzwischen geloescht ist. */
  static Umsatz umsatz(Buchung b) throws RemoteException
  {
    if (b == null)
      return null;
    try
    {
      return (Umsatz) Settings.getDBService().createObject(Umsatz.class, Integer.toString(b.id));
    }
    catch (ObjectNotFoundException e)
    {
      return null;
    }
  }

  static UmsatzTyp kategorie(Buchung b) throws RemoteException
  {
    Umsatz u = umsatz(b);
    return u == null ? null : u.getUmsatzTyp();
  }

  /** Vorlage fuer eine neue regelmaessige Zahlung. */
  static Posten muster(Umsatz u) throws Exception
  {
    int id = Integer.parseInt(u.getID());
    LocalDate d = new java.sql.Date(u.getDatum().getTime()).toLocalDate();
    for (Buchung b : Datenbank.buchungen(d))
    {
      if (b.id != id)
        continue;
      Posten p = new Posten();
      p.bezeichnung = b.name.substring(0, Math.min(100, b.name.length()));
      p.betrag = b.betrag;
      p.faellig = b.datum;
      p.name = b.name;
      p.iban = b.iban;
      p.glaeubiger = b.glaeubiger;
      p.mandat = b.mandat;
      return p;
    }
    throw new ApplicationException("Der Umsatz wurde nicht gefunden.");
  }

  static String rhythmus(int monate)
  {
    switch (monate)
    {
      case 1:
        return "monatlich";
      case 2:
        return "alle zwei Monate";
      case 3:
        return "vierteljährlich";
      case 6:
        return "halbjährlich";
      case 12:
        return "jährlich";
      default:
        return "alle " + monate + " Monate";
    }
  }
}
