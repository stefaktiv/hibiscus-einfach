/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.stefaktiv.hibiscus.haushalt.rechnung.Erkennung;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.util.ApplicationException;

/** In den Umsaetzen gefundene regelmaessige Zahlungen zum Uebernehmen oder Ausblenden. */
public class PostenVorschlaege extends AbstractView
{
  /** Eine Zeile der Tabelle. */
  public static class Zeile
  {
    final Posten p;
    private final List<Buchung> buchungen;

    Zeile(Posten p, List<Buchung> buchungen)
    {
      this.p = p;
      this.buchungen = buchungen;
    }

    public String getBezeichnung()
    {
      return p.bezeichnung;
    }

    public String getRhythmus()
    {
      return Zahlungen.rhythmus(p.monate);
    }

    public Double getBetrag()
    {
      return p.betrag;
    }

    public Double getJahr()
    {
      return p.jeMonat() * 12;
    }

    public Date getLetzte()
    {
      return buchungen.isEmpty() ? null : Hilfe.date(buchungen.get(buchungen.size() - 1).datum);
    }

    public Integer getAnzahl()
    {
      return buchungen.isEmpty() ? null : buchungen.size();
    }

    public String getHinweis()
    {
      return p.ausgeblendet ? "ausgeblendet" : p.streng ? "am gleichen Betrag erkannt" : "";
    }
  }

  private TablePart tabelle;

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Vorschläge für regelmäßige Zahlungen");
    boolean ausgeblendete = Boolean.TRUE.equals(getCurrentObject());
    Zahlungen daten = new Zahlungen();
    List<Zeile> zeilen = new ArrayList<>();
    for (Erkennung.Vorschlag v : daten.vorschlaege())
      zeilen.add(new Zeile(v.posten, v.buchungen));
    List<Posten> weg = daten.ausgeblendete();
    if (ausgeblendete)
      for (Posten p : weg)
        zeilen.add(new Zeile(p, List.of()));

    new SimpleContainer(getParent()).addText(zeilen.isEmpty() ? "Es gibt keine neuen Vorschläge."
        : "Setze Haken bei den Zahlungen, die du im Blick behalten willst. Rhythmus und Betrag kannst du später ändern. "
            + "Ausgeblendete Vorschläge erscheinen nicht wieder.", true);

    tabelle = new TablePart(zeilen, null);
    tabelle.setCheckable(true);
    tabelle.addColumn("Bezeichnung", "bezeichnung");
    tabelle.addColumn("Rhythmus", "rhythmus");
    tabelle.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    tabelle.addColumn("Im Jahr", "jahr", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    tabelle.addColumn("Zuletzt", "letzte", new DateFormatter());
    tabelle.addColumn("Zahlungen", "anzahl", null, false, Column.ALIGN_RIGHT);
    tabelle.addColumn("Hinweis", "hinweis");
    tabelle.paint(getParent());
    tabelle.setChecked(zeilen.toArray(), false);

    ButtonArea b = new ButtonArea();
    if (!weg.isEmpty() && !ausgeblendete)
      b.addButton("Ausgeblendete zeigen (" + weg.size() + ")", x -> GUI.startView(PostenVorschlaege.class, Boolean.TRUE), null, false,
          "system-search.png");
    b.addButton("Alle markieren", x -> tabelle.setChecked(zeilen.toArray(), true), null, false, "emblem-default.png");
    b.addButton("Markierte ausblenden", x -> Hilfe.ausfuehren(() -> speichern(true)), null, false, "user-trash-full.png");
    b.addButton("Markierte übernehmen", x -> Hilfe.ausfuehren(() -> speichern(false)), null, true, "document-save.png");
    b.paint(getParent());
  }

  private void speichern(boolean ausblenden) throws Exception
  {
    List<Posten> l = new ArrayList<>();
    for (Object o : tabelle.getItems(true))
      l.add(((Zeile) o).p);
    if (l.isEmpty())
      throw new ApplicationException("Bitte zuerst Haken setzen.");
    for (Posten p : l)
      p.ausgeblendet = ausblenden;
    Datenbank.speichernPosten(l);
    Hilfe.meldung(l.size() + (ausblenden ? " ausgeblendet" : " übernommen"));
    if (new Zahlungen().vorschlaege().isEmpty())
      GUI.startView(PostenListe.class, null);
    else
      GUI.startView(PostenVorschlaege.class, null);
  }
}
