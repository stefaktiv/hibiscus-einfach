/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.Automatik;
import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Regel;
import de.stefaktiv.hibiscus.haushalt.daten.Splitkategorie;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk;
import de.stefaktiv.hibiscus.haushalt.rechnung.Wiederholung;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.util.ApplicationException;

/** Umsaetze, die aufgeteilt gehoeren, es aber noch nicht sind: wegen einer Regel oder einer frueheren Aufteilung. */
public class Wiederholungen extends AbstractView
{
  /** Reicht auch fuer jaehrliche Zahlungen. */
  private static final int MONATE = 14;

  /** Zeile der Tabelle. */
  public static class Zeile
  {
    final Buchung b;
    /** Teile, die ohne Aenderung passen, oder null. */
    final List<Teil> teile;
    private final String hinweis;
    private final String vorlage;

    Zeile(Buchung b, List<Teil> teile, String hinweis, String vorlage)
    {
      this.b = b;
      this.teile = teile;
      this.hinweis = hinweis;
      this.vorlage = vorlage;
    }

    public Date getDatum()
    {
      return Hilfe.date(b.datum);
    }

    public String getName()
    {
      return b.name;
    }

    public Double getBetrag()
    {
      return b.betrag;
    }

    public String getVorlage()
    {
      return vorlage;
    }

    public String getHinweis()
    {
      return hinweis;
    }
  }

  /** Was beim Aufteilen eines Umsatzes als Vorlage dient. */
  static class Vorlage
  {
    String knopf;
    List<Teil> teile;
    /** Regel, die den Umsatz erkennt, oder null. */
    Regel regel;
  }

  static List<Zeile> offene() throws Exception
  {
    Map<Integer, List<Teil>> teile = Datenbank.teile();
    Regelwerk w = Automatik.pruefen(Datenbank.regeln());
    if (teile.isEmpty() && w.pruefen.isEmpty() && w.aufteilen.isEmpty())
      return List.of();
    Map<String, String> namen = Aufteilen.namen();
    List<Zeile> l = new ArrayList<>();
    Set<Integer> fertig = new HashSet<>(Datenbank.ungeteilt());
    w.aufteilen.forEach((b, t) -> l.add(new Zeile(b, t, "passt zu einer Regel", Aufteilen.text(t, namen))));
    w.pruefen.forEach((b, r) -> l.add(new Zeile(b, null, "Betrag weicht von der Regel ab", "Regel „" + r.bezeichnung + "“: " + RegelDetail.text(r, namen))));
    for (Zeile z : l)
      fertig.add(z.b.id);
    if (!teile.isEmpty())
      for (Wiederholung x : Wiederholung.suchen(Datenbank.buchungen(LocalDate.now().minusMonths(MONATE)), teile.keySet()))
        if (!fertig.contains(x.umsatz.id))
          l.add(new Zeile(x.umsatz, x.gleicherBetrag() ? teile.get(x.vorlage.id) : null,
              x.gleicherBetrag() ? "gleicher Betrag wie zuletzt" : "Betrag weicht ab, bitte anpassen",
              x.vorlage.datum.format(Hilfe.DATUM) + ": " + Aufteilen.text(teile.get(x.vorlage.id), namen)));
    l.sort(java.util.Comparator.comparing((Zeile z) -> z.b.datum).reversed());
    return l;
  }

  /** Vorlage fuer einen einzelnen Umsatz. Auch spaetere Umsaetze sind hier erlaubt. */
  static Vorlage vorlage(Umsatz u) throws Exception
  {
    Vorlage v = new Vorlage();
    Map<Integer, List<Teil>> teile = Datenbank.teile();
    LocalDate tag = new java.sql.Date(u.getDatum().getTime()).toLocalDate();
    int id = Integer.parseInt(u.getID());
    Buchung ziel = null;
    List<Buchung> vorlagen = new ArrayList<>();
    for (Buchung b : Datenbank.buchungen(tag.minusMonths(MONATE)))
    {
      if (b.id == id)
        ziel = b;
      else if (teile.containsKey(b.id))
        vorlagen.add(b);
    }
    if (ziel == null)
      return v;
    for (Regel r : Datenbank.regeln())
      if (Regelwerk.erkennt(r, ziel) && (v.regel == null || r.ab.isAfter(v.regel.ab)))
        v.regel = r;
    if (v.regel != null)
    {
      v.knopf = "Nach Regel aufteilen";
      v.teile = Regelwerk.teile(v.regel, ziel);
      if (v.teile == null)
      {
        v.teile = new ArrayList<>();
        for (Teil t : v.regel.teile)
          if (!t.rest)
            v.teile.add(new Teil(t.cent, t.kategorieId, t.notiz));
      }
      return v;
    }
    Wiederholung w = Wiederholung.vorlage(ziel, vorlagen);
    if (w != null)
    {
      v.knopf = "Wie am " + w.vorlage.datum.format(Hilfe.DATUM) + " aufteilen";
      v.teile = Datenbank.teile(w.vorlage.id);
    }
    return v;
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Aufteilungen prüfen");
    List<Zeile> zeilen = offene();
    long gleiche = zeilen.stream().filter(z -> z.teile != null).count();

    SimpleContainer c = new SimpleContainer(getParent());
    c.addText(zeilen.isEmpty() ? "Zurzeit gibt es nichts zu prüfen."
        : "Diese Umsätze passen zu einer Regel oder einer früheren Aufteilung. Weicht der Betrag ab, den Umsatz doppelt anklicken und die Teile anpassen. "
            + "Soll ein Umsatz ungeteilt bleiben, mit der rechten Maustaste „Nicht aufteilen“ wählen.", true);
    TablePart t = new TablePart(zeilen, x -> Hilfe.ausfuehren(() -> oeffnen((Zeile) x)));
    t.addColumn("Datum", "datum", new DateFormatter());
    t.addColumn("Name", "name");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Hinweis", "hinweis");
    t.addColumn("Vorlage", "vorlage");
    t.setMulti(false);
    t.setSummary(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Aufteilen...", x -> Hilfe.ausfuehren(() -> oeffnen((Zeile) x)), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Nicht aufteilen", x -> Hilfe.ausfuehren(() -> {
      Datenbank.nichtAufteilen(((Zeile) x).b.id);
      Splitkategorie.abgleichen();
      GUI.startView(Wiederholungen.class, null);
    }), "list-remove.png"));
    t.setContextMenu(m);
    t.paint(getParent());

    ButtonArea b = new ButtonArea();
    if (gleiche > 0)
      b.addButton("Alle mit passendem Betrag aufteilen (" + gleiche + ")", x -> Hilfe.ausfuehren(() -> {
        Map<Integer, List<Teil>> neu = new HashMap<>();
        for (Zeile z : zeilen)
          if (z.teile != null)
            neu.put(z.b.id, z.teile);
        Datenbank.aufteilen(neu);
        Splitkategorie.abgleichen();
        Hilfe.meldung("Aufgeteilt: " + neu.size());
        GUI.startView(Wiederholungen.class, null);
      }), null, true, "document-save.png");
    b.paint(getParent());
  }

  private static void oeffnen(Zeile z) throws Exception
  {
    Umsatz u = Zahlungen.umsatz(z.b);
    if (u == null)
      throw new ApplicationException("Den Umsatz gibt es nicht mehr.");
    Aufteilen.oeffnen(u);
  }
}
