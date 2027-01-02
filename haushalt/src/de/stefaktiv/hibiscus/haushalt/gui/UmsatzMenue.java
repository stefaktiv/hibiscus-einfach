/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.List;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich;
import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.dialogs.ListDialog;
import de.willuhn.jameica.gui.extension.Extendable;
import de.willuhn.jameica.gui.extension.Extension;
import de.willuhn.jameica.gui.parts.CheckedContextMenuItem;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.ContextMenuItem;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/** Ergaenzt das Kontextmenue der Umsatzliste von Hibiscus. */
public class UmsatzMenue implements Extension
{
  @Override
  public void extend(Extendable e)
  {
    if (!(e instanceof ContextMenu))
      return;
    try
    {
      ContextMenu m = new ContextMenu();
      m.setText("Regelmäßige Zahlung");
      m.addItem(new Eintrag("Neu anlegen...", c -> Hilfe.ausfuehren(() -> anlegen(umsaetze(c).get(0))), "document-new.png", true));
      m.addItem(new Eintrag("Zuordnen...", c -> Hilfe.ausfuehren(() -> zuordnen(umsaetze(c))), "list-add.png", false));
      m.addItem(new Eintrag("Gehört zu keiner", c -> Hilfe.ausfuehren(() -> {
        Datenbank.zuordnen(ids(umsaetze(c)), Abgleich.KEINE);
        Hilfe.meldung("Zuordnung entfernt");
      }), "list-remove.png", false));
      m.addItem(new Eintrag("Wieder automatisch zuordnen", c -> Hilfe.ausfuehren(() -> {
        Datenbank.zuordnen(ids(umsaetze(c)), null);
        Hilfe.meldung("Wird wieder automatisch zugeordnet");
      }), "view-refresh.png", false));
      ((ContextMenu) e).addItem(ContextMenuItem.SEPARATOR);
      ((ContextMenu) e).addItem(new Eintrag("Auf Kategorien aufteilen...", c -> Hilfe.ausfuehren(() -> Aufteilen.oeffnen(umsaetze(c).get(0))),
          "x-office-spreadsheet.png", true));
      ((ContextMenu) e).addMenu(m);
      ContextMenu v = new ContextMenu();
      v.setText("Dieselbe Zahlung auf zwei Konten");
      v.addItem(new Eintrag("Markierte verknüpfen", c -> Hilfe.ausfuehren(() -> Verknuepfen.vonHand(ids(umsaetze(c)))), "list-add.png", false));
      v.addItem(new Eintrag("Verknüpfung lösen", c -> Hilfe.ausfuehren(() -> Verknuepfen.loesen(ids(umsaetze(c)))), "list-remove.png", false));
      ((ContextMenu) e).addMenu(v);
    }
    catch (Exception x)
    {
      Logger.error("Haushalt: Kontextmenue konnte nicht erweitert werden", x);
    }
  }

  /** Nur fuer gebuchte Umsaetze. */
  private static class Eintrag extends CheckedContextMenuItem
  {
    private final boolean einzeln;

    Eintrag(String text, Action a, String bild, boolean einzeln)
    {
      super(text, a, bild);
      this.einzeln = einzeln;
    }

    @Override
    public boolean isEnabledFor(Object o)
    {
      try
      {
        return !umsaetze(o).isEmpty() && (!einzeln || umsaetze(o).size() == 1) && super.isEnabledFor(o);
      }
      catch (Exception e)
      {
        return false;
      }
    }
  }

  private static List<Umsatz> umsaetze(Object o) throws Exception
  {
    List<Umsatz> l = new ArrayList<>();
    for (Object x : o instanceof Object[] ? (Object[]) o : new Object[] { o })
      if (x instanceof Umsatz && !((Umsatz) x).hasFlag(Umsatz.FLAG_NOTBOOKED) && !((Umsatz) x).isNewObject())
        l.add((Umsatz) x);
    return l;
  }

  private static List<Integer> ids(List<Umsatz> l) throws Exception
  {
    List<Integer> ids = new ArrayList<>();
    for (Umsatz u : l)
      ids.add(Integer.valueOf(u.getID()));
    return ids;
  }

  private static void anlegen(Umsatz u) throws Exception
  {
    Posten p = Zahlungen.muster(u);
    GUI.startView(PostenDetail.class, p);
  }

  private static void zuordnen(List<Umsatz> l) throws Exception
  {
    List<Wahl> wahl = new ArrayList<>();
    for (Posten p : Datenbank.posten())
      if (!p.ausgeblendet)
        wahl.add(new Wahl(p));
    if (wahl.isEmpty())
      throw new ApplicationException("Es gibt noch keine regelmäßigen Zahlungen.");
    ListDialog d = new ListDialog(wahl, ListDialog.POSITION_MOUSE);
    d.setTitle("Regelmäßige Zahlung auswählen");
    d.addColumn("Bezeichnung", "bezeichnung");
    d.addColumn("Betrag", "betrag");
    d.addColumn("Rhythmus", "rhythmus");
    Object o = d.open();
    if (!(o instanceof Wahl))
      return;
    Datenbank.zuordnen(ids(l), ((Wahl) o).p.id);
    Hilfe.meldung("Zugeordnet zu „" + ((Wahl) o).p.bezeichnung + "“");
  }

  /** Eintrag im Auswahldialog. */
  public static class Wahl
  {
    final Posten p;

    Wahl(Posten p)
    {
      this.p = p;
    }

    public String getBezeichnung()
    {
      return p.bezeichnung;
    }

    public String getBetrag()
    {
      return Hilfe.euro(p.betrag);
    }

    public String getRhythmus()
    {
      return Zahlungen.rhythmus(p.monate);
    }
  }
}
