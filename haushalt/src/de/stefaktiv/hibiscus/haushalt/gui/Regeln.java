/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.Automatik;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Regel;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.SimpleContainer;

/** Alle Regeln zum Aufteilen. */
public class Regeln extends AbstractView
{
  /** Zeile der Tabelle. */
  public static class Zeile
  {
    final Regel r;
    private final String teile;

    Zeile(Regel r, String teile)
    {
      this.r = r;
      this.teile = teile;
    }

    public String getBezeichnung()
    {
      return r.bezeichnung;
    }

    public String getMerkmale()
    {
      List<String> l = new ArrayList<>();
      dazu(l, "Name", r.name);
      dazu(l, "Zweck", r.suchtext);
      dazu(l, "IBAN", r.iban);
      dazu(l, "Gläubiger-ID", r.glaeubiger);
      dazu(l, "Mandat", r.mandat);
      return String.join(", ", l);
    }

    private static void dazu(List<String> l, String was, String wert)
    {
      if (wert != null)
        l.add(was + " " + wert);
    }

    public String getTeile()
    {
      return teile;
    }

    public Date getAb()
    {
      return Hilfe.date(r.ab);
    }

    public String getStatus()
    {
      return r.aktiv ? "an" : "aus";
    }
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Regeln zum Aufteilen");
    Map<String, String> namen = Aufteilen.namen();
    List<Zeile> l = new ArrayList<>();
    for (Regel r : Datenbank.regeln())
      l.add(new Zeile(r, RegelDetail.text(r, namen)));
    new SimpleContainer(getParent()).addText("Nach jedem Abruf teilt das Plugin passende Umsätze von selbst auf. Passt der Gesamtbetrag nicht zur Regel, "
        + "bleibt der Umsatz ungeteilt und steht unter „Aufteilungen prüfen“.", true);
    TablePart t = new TablePart(l, x -> GUI.startView(RegelDetail.class, ((Zeile) x).r));
    t.addColumn("Bezeichnung", "bezeichnung");
    t.addColumn("Status", "status");
    t.addColumn("Gilt ab", "ab", new DateFormatter());
    t.addColumn("Aufteilung", "teile");
    t.addColumn("Erkannt an", "merkmale");
    t.setMulti(false);
    t.setSummary(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Bearbeiten...", x -> GUI.startView(RegelDetail.class, ((Zeile) x).r), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Löschen...", x -> Hilfe.ausfuehren(() -> {
      if (!Hilfe.fragen("Regel „" + ((Zeile) x).r.bezeichnung + "“ löschen? Schon aufgeteilte Umsätze bleiben aufgeteilt."))
        return;
      Datenbank.loeschen(((Zeile) x).r);
      GUI.startView(Regeln.class, null);
    }), "user-trash-full.png"));
    t.setContextMenu(m);
    t.paint(getParent());
    ButtonArea b = new ButtonArea();
    b.addButton("Aufteilungen prüfen", x -> GUI.startView(Wiederholungen.class, null), null, false, "edit-copy.png");
    b.addButton("Jetzt anwenden", x -> Hilfe.ausfuehren(() -> Hilfe.meldung(Automatik.text(Automatik.anwenden()))), null, false, "view-refresh.png");
    b.addButton("Neue Regel", x -> GUI.startView(RegelDetail.class, null), null, true, "document-new.png");
    b.paint(getParent());
  }
}
