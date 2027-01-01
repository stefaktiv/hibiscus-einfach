/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.swt.SWT;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.gui.Auswertung.Anteil;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.hbci.gui.action.UmsatzDetail;

/** Einnahmen und Ausgaben je Kategorie. Aufgeteilte Umsaetze zaehlen mit ihren Teilen. */
public class Kategorien extends AbstractView
{
  private static final String GANZ = "ganzes Jahr";

  /** Was angezeigt wird. */
  static class Wahl
  {
    int jahr = LocalDate.now().getYear();
    /** 0 = ganzes Jahr. */
    int monat = 0;
    /** true, wenn die Umsaetze einer Kategorie gezeigt werden. */
    boolean umsaetze;
    /** null = ohne Kategorie. */
    String kategorie;
  }

  /** Summen einer Kategorie. */
  public static class Zeile
  {
    final String id;
    private final String name;
    double einnahmen;
    double ausgaben;
    int anzahl;

    Zeile(String id, String name)
    {
      this.id = id;
      this.name = name;
    }

    public String getName()
    {
      return name;
    }

    public Double getEinnahmen()
    {
      return einnahmen == 0 ? null : (Double) einnahmen;
    }

    public Double getAusgaben()
    {
      return ausgaben == 0 ? null : (Double) ausgaben;
    }

    public Double getSaldo()
    {
      return einnahmen + ausgaben;
    }

    public Integer getAnzahl()
    {
      return anzahl;
    }
  }

  /** Ein Umsatz oder Teil in der Einzelansicht. */
  public static class Einzeln
  {
    final Anteil a;
    private final String kategorie;

    Einzeln(Anteil a, String kategorie)
    {
      this.a = a;
      this.kategorie = kategorie;
    }

    public Date getDatum()
    {
      return Hilfe.date(a.datum);
    }

    public String getName() throws Exception
    {
      return a.umsatz.getGegenkontoName();
    }

    public String getZweck() throws Exception
    {
      return a.umsatz.getZweck();
    }

    public String getKategorie()
    {
      return kategorie;
    }

    public Double getBetrag()
    {
      return a.betrag;
    }

    public String getNotiz() throws Exception
    {
      String n = Hilfe.leer(a.notiz);
      return a.teil ? ("Teil von " + Hilfe.euro(a.umsatz.getBetrag()) + (n.isEmpty() ? "" : ": " + n)) : n;
    }
  }

  private Wahl w;

  @Override
  public void bind() throws Exception
  {
    w = getCurrentObject() instanceof Wahl ? (Wahl) getCurrentObject() : new Wahl();
    LocalDate von = LocalDate.of(w.jahr, w.monat == 0 ? 1 : w.monat, 1);
    LocalDate bis = YearMonth.of(w.jahr, w.monat == 0 ? 12 : w.monat).atEndOfMonth();
    Auswertung d = new Auswertung(von, bis);

    SimpleContainer c = new SimpleContainer(getParent());
    zeitraum(c);
    if (w.umsaetze)
      einzeln(c, d);
    else
      summen(c, d);
  }

  private void zeitraum(SimpleContainer c) throws Exception
  {
    List<Integer> jahre = new ArrayList<>();
    for (int j = Math.max(w.jahr, LocalDate.now().getYear()); j >= Math.min(w.jahr, Datenbank.erstesJahr()); --j)
      jahre.add(j);
    SelectInput jahr = new SelectInput(jahre, w.jahr);
    jahr.setName("Jahr");
    List<String> monate = new ArrayList<>();
    monate.add(GANZ);
    for (Month m : Month.values())
      monate.add(m.getDisplayName(TextStyle.FULL_STANDALONE, Locale.GERMAN));
    SelectInput monat = new SelectInput(monate, monate.get(w.monat));
    monat.setName("Monat");
    org.eclipse.swt.widgets.Listener l = e -> {
      int j = (Integer) jahr.getValue();
      int m = monate.indexOf(monat.getValue());
      if (e.type != SWT.Selection || (j == w.jahr && m == w.monat))
        return;
      w.jahr = j;
      w.monat = m;
      GUI.startView(Kategorien.class, w);
    };
    jahr.addListener(l);
    monat.addListener(l);
    c.addInput(jahr);
    c.addInput(monat);
  }

  private void summen(SimpleContainer c, Auswertung d) throws Exception
  {
    GUI.getView().setTitle("Summen je Kategorie");
    Map<String, Zeile> zeilen = new HashMap<>();
    double ein = 0;
    double aus = 0;
    double ignoriert = 0;
    for (Anteil a : d.anteile)
    {
      if (d.ignoriert(a.kategorieId))
      {
        ignoriert += Math.abs(a.betrag);
        continue;
      }
      ein += Math.max(0, a.betrag);
      aus += Math.min(0, a.betrag);
      // Oberkategorien enthalten ihre Unterkategorien
      for (String id : a.kategorieId == null ? java.util.Collections.<String> singleton(null) : d.pfad(a.kategorieId))
      {
        Zeile z = zeilen.get(id);
        if (z == null)
          zeilen.put(id, z = new Zeile(id, d.name(id)));
        z.einnahmen += Math.max(0, a.betrag);
        z.ausgaben += Math.min(0, a.betrag);
        z.anzahl++;
      }
    }
    c.addText("Einnahmen " + Hilfe.euro(ein) + "   Ausgaben " + Hilfe.euro(aus) + "   Saldo " + Hilfe.euro(ein + aus) + "\n"
        + "Oberkategorien enthalten ihre Unterkategorien. Aufgeteilte Umsätze zählen mit ihren Teilen. Ein Doppelklick zeigt die Umsätze."
        + (ignoriert > 0 ? " Kategorien, die in Hibiscus von Auswertungen ausgenommen sind, fehlen hier." : ""), true);
    List<Zeile> l = new ArrayList<>(zeilen.values());
    l.sort(Comparator.comparing((Zeile z) -> z.id == null).thenComparing(z -> z.name, String.CASE_INSENSITIVE_ORDER));
    TablePart t = new TablePart(l, x -> Hilfe.ausfuehren(() -> zeigen((Zeile) x)));
    t.addColumn("Kategorie", "name");
    t.addColumn("Einnahmen", "einnahmen", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Ausgaben", "ausgaben", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Saldo", "saldo", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Umsätze", "anzahl", null, false, Column.ALIGN_RIGHT);
    t.setMulti(false);
    t.setSummary(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Umsätze zeigen", x -> Hilfe.ausfuehren(() -> zeigen((Zeile) x)), "document-open.png"));
    t.setContextMenu(m);
    t.paint(getParent());
    int offen = Wiederholungen.offene().size();
    if (offen > 0)
    {
      ButtonArea b = new ButtonArea();
      b.addButton("Aufteilungen prüfen (" + offen + ")...", x -> GUI.startView(Wiederholungen.class, null), null, false, "edit-copy.png");
      b.paint(getParent());
    }
  }

  private void zeigen(Zeile z)
  {
    Wahl n = new Wahl();
    n.jahr = w.jahr;
    n.monat = w.monat;
    n.umsaetze = true;
    n.kategorie = z.id;
    GUI.startView(Kategorien.class, n);
  }

  private void einzeln(SimpleContainer c, Auswertung d) throws Exception
  {
    GUI.getView().setTitle("Umsätze: " + (d.kategorien.containsKey(w.kategorie) ? d.name(w.kategorie) : d.name(null)));
    List<Einzeln> l = new ArrayList<>();
    double summe = 0;
    for (Anteil a : d.anteile)
    {
      Set<String> pfad = d.pfad(a.kategorieId);
      if (w.kategorie == null ? a.kategorieId != null : !pfad.contains(w.kategorie) || d.ignoriert(a.kategorieId))
        continue;
      l.add(new Einzeln(a, d.name(a.kategorieId)));
      summe += a.betrag;
    }
    l.sort(Comparator.comparing((Einzeln e) -> e.a.datum).reversed());
    c.addText(l.size() + (l.size() == 1 ? " Umsatz" : " Umsätze") + ", zusammen " + Hilfe.euro(summe) + ".", true);
    TablePart t = new TablePart(l, x -> Hilfe.ausfuehren(() -> new UmsatzDetail().handleAction(((Einzeln) x).a.umsatz)));
    t.addColumn("Datum", "datum", new DateFormatter());
    t.addColumn("Name", "name");
    t.addColumn("Verwendungszweck", "zweck");
    t.addColumn("Kategorie", "kategorie");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Notiz", "notiz");
    t.setMulti(false);
    t.setSummary(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Umsatz öffnen",
        x -> Hilfe.ausfuehren(() -> new UmsatzDetail().handleAction(((Einzeln) x).a.umsatz)), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Auf Kategorien aufteilen...",
        x -> Hilfe.ausfuehren(() -> Aufteilen.oeffnen(((Einzeln) x).a.umsatz)), "x-office-spreadsheet.png"));
    t.setContextMenu(m);
    t.paint(getParent());
  }
}
