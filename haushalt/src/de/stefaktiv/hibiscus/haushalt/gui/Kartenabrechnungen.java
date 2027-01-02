/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import de.stefaktiv.hibiscus.haushalt.Automatik;
import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Splitkategorie;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.stefaktiv.hibiscus.haushalt.daten.Verknuepfungen;
import de.stefaktiv.hibiscus.haushalt.karte.Kartenzugang;
import de.stefaktiv.hibiscus.haushalt.paypal.Zugang;
import de.stefaktiv.hibiscus.haushalt.rechnung.Kartenabrechnung;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedContextMenuItem;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.LabelGroup;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.action.UmsatzAssign;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.util.ApplicationException;

/** Sammelabbuchungen einer Kreditkarte und die Kartenumsaetze, aus denen sie bestehen. */
public class Kartenabrechnungen extends AbstractView
{
  private static final String NEU = "Vorschläge";
  private static final String OFFEN = "Nicht zugeordnet";
  private static final String FERTIG = "Zugeordnet";
  private static final String WAEHLEN = "bitte auswählen";

  /** Was angezeigt wird. Jameica gibt es beim Zurueckkommen wieder mit. */
  private static class Wahl
  {
    Integer karte;
    String zeigen = NEU;
    /** Abrechnung, deren Umsaetze zu sehen sind, oder null. */
    Paar paar;
  }

  /** Zeile der Tabelle. */
  public static class Zeile
  {
    final Paar paar;
    final Buchung b;
    private final String hinweis;

    Zeile(Paar paar, Buchung b, String hinweis)
    {
      this.paar = paar;
      this.b = b;
      this.hinweis = hinweis;
    }

    public Date getDatum()
    {
      return Hilfe.date(b.datum);
    }

    public Double getBetrag()
    {
      return b.betrag;
    }

    public String getName()
    {
      return b.name;
    }

    public String getZweck()
    {
      return b.zweck.replaceAll("\\s+", " ");
    }

    public String getHinweis()
    {
      return hinweis;
    }

    public Integer getAnzahl()
    {
      return paar == null ? null : paar.zahlungen.size();
    }

    public String getZeitraum()
    {
      if (paar == null)
        return "";
      LocalDate von = paar.zahlungen.stream().map(x -> x.datum).min(LocalDate::compareTo).get();
      LocalDate bis = paar.zahlungen.stream().map(x -> x.datum).max(LocalDate::compareTo).get();
      return von.format(Hilfe.DATUM) + " bis " + bis.format(Hilfe.DATUM);
    }

    /** So viele Umsaetze haben noch keine Kategorie. */
    public Integer getOhne()
    {
      return paar == null ? null : (int) paar.zahlungen.stream().filter(x -> x.kategorieId == null).count();
    }
  }

  private Wahl w;

  @Override
  public void bind() throws Exception
  {
    w = getCurrentObject() instanceof Wahl ? (Wahl) getCurrentObject() : new Wahl();
    if (w.paar != null)
    {
      umsaetze();
      return;
    }
    GUI.getView().setTitle("Kartenabrechnungen zuordnen");
    LabelGroup g = new LabelGroup(getParent(), "Sammelabbuchung und Kartenumsätze");
    List<Konto> karten = Kartenzugang.konten();
    if (karten.isEmpty())
    {
      g.addText("Es gibt noch kein Kartenkonto. Anlegen kannst du es unter „Amazon Visa einrichten“.", true);
      return;
    }
    Konto karte = karten.get(0);
    for (Konto k : karten)
      if (w.karte != null && w.karte.equals(Integer.valueOf(k.getID())))
        karte = k;
    int id = Integer.parseInt(karte.getID());
    w.karte = id;
    Integer giro = Verknuepfungen.abbuchungskonto(id);

    g.addText("Die Karte wird in einer Summe vom Girokonto abgebucht. Zugeordnet wird eine Abbuchung nur, wenn die Kartenumsätze zusammen genau "
        + "diesen Betrag ergeben. Danach zählt jeder Kartenumsatz mit seiner eigenen Kategorie, die Abbuchung und die Gutschrift auf der Karte "
        + "zählen nicht mehr mit. Haben sie keine Kategorie, bekommen sie in Hibiscus „" + Verknuepfungen.NAME + "“. Eine, die schon da ist, bleibt.", true);
    if (karten.size() > 1)
    {
      SelectInput kw = konten(karten, karte);
      kw.addListener(e -> WisoAnsicht.starten(y -> Hilfe.ausfuehren(() -> {
        if (!(kw.getValue() instanceof Konto) || Integer.valueOf(((Konto) kw.getValue()).getID()).equals(w.karte))
          return;
        w.karte = Integer.valueOf(((Konto) kw.getValue()).getID());
        neu();
      })));
      g.addLabelPair("Karte", kw);
    }
    List<Object> konten = new ArrayList<>();
    konten.add(WAEHLEN);
    Object gewaehlt = WAEHLEN;
    for (Konto k : KontoUtil.getKonten(KontoFilter.ALL))
    {
      if (Zugang.zustaendig(k) || Kartenzugang.zustaendig(k))
        continue;
      konten.add(k);
      if (Integer.valueOf(k.getID()).equals(giro))
        gewaehlt = k;
    }
    SelectInput konto = konten(konten, gewaehlt);
    konto.addListener(e -> WisoAnsicht.starten(y -> Hilfe.ausfuehren(() -> {
      Object o = konto.getValue();
      Integer n = o instanceof Konto ? Integer.valueOf(((Konto) o).getID()) : null;
      if (o == null || java.util.Objects.equals(n, giro))
        return;
      Verknuepfungen.abbuchungskonto(id, n == null ? null : (Konto) o);
      neu();
    })));
    g.addLabelPair("Abgebucht von", konto);
    CheckboxInput auto = new CheckboxInput(Verknuepfungen.kartenAutomatisch());
    auto.addListener(e -> Verknuepfungen.kartenAutomatisch(Boolean.TRUE.equals(auto.getValue())));
    g.addCheckbox(auto, "Nach jedem Abruf automatisch zuordnen, was eindeutig aufgeht");
    if (giro == null)
    {
      g.addText("Wähle zuerst das Girokonto aus, von dem die Karte abgebucht wird.", true);
      return;
    }

    Kartenabrechnung a = Verknuepfungen.abrechnungen(id, giro, LocalDate.of(1900, 1, 1));
    List<Paar> fertig = Verknuepfungen.lesen().abrechnungen.values().stream().distinct().filter(x -> x.zahlungen.get(0).kontoId == id)
        .collect(Collectors.toList());
    List<Paar> sicher = a.paare.stream().filter(x -> x.sicher).collect(Collectors.toList());
    g.addText("Vorschläge: " + a.paare.size() + ", davon eindeutig: " + sicher.size() + ". Nicht zugeordnet: " + a.offen.size() + ". Schon zugeordnet: "
        + fertig.size() + ".", true);
    SelectInput wahl = new SelectInput(List.of(NEU, OFFEN, FERTIG), w.zeigen);
    wahl.addListener(e -> {
      if (wahl.getValue() == null || wahl.getValue().equals(w.zeigen))
        return;
      w.zeigen = (String) wahl.getValue();
      neu();
    });
    g.addLabelPair("Anzeigen", wahl);

    List<Zeile> zeilen = new ArrayList<>();
    if (w.zeigen.equals(NEU))
      for (Paar x : a.paare)
        zeilen.add(new Zeile(x, x.abbuchung, x.grund));
    else if (w.zeigen.equals(OFFEN))
      for (Kartenabrechnung.Offen x : a.offen)
        zeilen.add(new Zeile(null, x.abbuchung, x.grund));
    else
      for (Paar x : fertig)
        zeilen.add(new Zeile(x, x.abbuchung, x.einzahlung == null ? "ohne Gutschrift auf der Karte" : ""));
    zeilen.sort((x, y) -> y.b.datum.compareTo(x.b.datum));

    TablePart t = new TablePart(zeilen, x -> Hilfe.ausfuehren(() -> oeffnen((Zeile) x)));
    t.addColumn("Abbuchung", "datum", new DateFormatter());
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Kartenumsätze", "anzahl", null, false, Column.ALIGN_RIGHT);
    t.addColumn("Zeitraum", "zeitraum");
    t.addColumn("Ohne feste Kategorie", "ohne", null, false, Column.ALIGN_RIGHT);
    t.addColumn("Hinweis", "hinweis");
    t.addColumn("Auftraggeber", "name");
    t.addColumn("Text der Abbuchung", "zweck");
    t.setMulti(true);
    ContextMenu m = new ContextMenu();
    if (!w.zeigen.equals(OFFEN))
      m.addItem(new CheckedSingleContextMenuItem("Kartenumsätze zeigen...", x -> Hilfe.ausfuehren(() -> oeffnen((Zeile) x)), "document-open.png"));
    if (w.zeigen.equals(NEU))
    {
      m.addItem(new CheckedContextMenuItem("Zuordnen", x -> Hilfe.ausfuehren(() -> speichern(paare(x))), "list-add.png"));
      m.addItem(new CheckedContextMenuItem("Gehört nicht zusammen", x -> Hilfe.ausfuehren(() -> loesen(paare(x))), "list-remove.png"));
    }
    else if (w.zeigen.equals(FERTIG))
      m.addItem(new CheckedContextMenuItem("Zuordnung lösen", x -> Hilfe.ausfuehren(() -> loesen(paare(x))), "list-remove.png"));
    t.setContextMenu(m);
    t.paint(getParent());

    ButtonArea b = new ButtonArea();
    if (w.zeigen.equals(NEU) && !zeilen.isEmpty())
    {
      b.addButton("Markierte zuordnen", x -> Hilfe.ausfuehren(() -> speichern(paare(t.getSelection()))), null, false, "list-add.png");
      if (!sicher.isEmpty())
        b.addButton("Alle eindeutigen zuordnen (" + sicher.size() + ")", x -> Hilfe.ausfuehren(() -> speichern(sicher)), null, true, "document-save.png");
    }
    b.paint(getParent());
  }

  private static SelectInput konten(List<?> l, Object gewaehlt) throws Exception
  {
    return new SelectInput(l, gewaehlt)
    {
      @Override
      protected String format(Object o)
      {
        try
        {
          return o instanceof Konto ? Startseite.name((Konto) o) + " (" + ((Konto) o).getKontonummer() + ")" : String.valueOf(o);
        }
        catch (Exception e)
        {
          return "";
        }
      }
    };
  }

  private void neu()
  {
    GUI.startView(Kartenabrechnungen.class, w);
  }

  private void oeffnen(Zeile z) throws Exception
  {
    if (z.paar == null)
      throw new ApplicationException("Zu dieser Abbuchung sind keine Kartenumsätze bekannt.");
    Wahl n = new Wahl();
    n.karte = w.karte;
    n.zeigen = w.zeigen;
    n.paar = z.paar;
    GUI.startView(Kartenabrechnungen.class, n);
  }

  /** Zeile mit einem Kartenumsatz. */
  public static class Einzeln
  {
    final Umsatz u;
    private final Buchung b;
    private final String kategorie;

    Einzeln(Umsatz u, Buchung b, String kategorie)
    {
      this.u = u;
      this.b = b;
      this.kategorie = kategorie;
    }

    public Date getDatum()
    {
      return Hilfe.date(b.datum);
    }

    public String getName()
    {
      return b.name;
    }

    public String getZweck()
    {
      return b.zweck.replaceAll("\\s+", " ");
    }

    public String getKategorie()
    {
      return kategorie;
    }

    public Double getBetrag()
    {
      return b.betrag;
    }
  }

  private void umsaetze() throws Exception
  {
    Paar p = w.paar;
    GUI.getView().setTitle("Kartenabrechnung vom " + p.abbuchung.datum.format(Hilfe.DATUM));
    LabelGroup g = new LabelGroup(getParent(), "Abbuchung " + Hilfe.euro(p.abbuchung.betrag));
    g.addText(p.zahlungen.size() + " Kartenumsätze ergeben zusammen " + Hilfe.euro(p.zahlungen.stream().mapToLong(b -> Math.round(b.betrag * 100)).sum() / 100.0)
        + ". Gib ihnen die Kategorien, mit denen sie in den Auswertungen zählen sollen. Es lassen sich mehrere markieren.", true);
    Map<String, String> namen = Aufteilen.namen();
    Map<Integer, List<Teil>> teile = Datenbank.teile();
    List<Einzeln> l = new ArrayList<>();
    for (Buchung b : p.zahlungen)
    {
      Umsatz u = (Umsatz) Settings.getDBService().createObject(Umsatz.class, String.valueOf(b.id));
      l.add(new Einzeln(u, b, teile.containsKey(b.id) ? Splitkategorie.NAME : u.getUmsatzTyp() == null ? "" : namen.getOrDefault(u.getUmsatzTyp().getID(), "")));
    }
    l.sort((x, y) -> y.b.datum.compareTo(x.b.datum));
    TablePart t = new TablePart(l, x -> Hilfe.ausfuehren(() -> zuweisen(x)));
    t.addColumn("Datum", "datum", new DateFormatter());
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Händler", "name");
    t.addColumn("Verwendungszweck", "zweck");
    t.addColumn("Kategorie", "kategorie");
    t.setMulti(true);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedContextMenuItem("Kategorie zuweisen...", x -> Hilfe.ausfuehren(() -> zuweisen(x)), "x-office-spreadsheet.png"));
    m.addItem(new CheckedSingleContextMenuItem("Auf Kategorien aufteilen...", x -> Hilfe.ausfuehren(() -> Aufteilen.oeffnen(((Einzeln) x).u)), "edit-copy.png"));
    t.setContextMenu(m);
    t.paint(getParent());
    ButtonArea b = new ButtonArea();
    b.addButton("Alle Abrechnungen", x -> {
      Wahl n = new Wahl();
      n.karte = w.karte;
      n.zeigen = w.zeigen;
      GUI.startView(Kartenabrechnungen.class, n);
    }, null, false, "go-previous.png");
    b.addButton("Kategorie zuweisen...", x -> Hilfe.ausfuehren(() -> zuweisen(t.getSelection())), null, true, "x-office-spreadsheet.png");
    b.paint(getParent());
  }

  private void zuweisen(Object o) throws Exception
  {
    Map<Integer, List<Teil>> teile = Datenbank.teile();
    List<Umsatz> l = new ArrayList<>();
    for (Object x : o instanceof Object[] ? (Object[]) o : new Object[] { o })
      if (x instanceof Einzeln)
        l.add(((Einzeln) x).u);
    if (l.isEmpty())
      throw new ApplicationException("Bitte mindestens einen Umsatz markieren.");
    for (Umsatz u : l)
      if (teile.containsKey(Integer.valueOf(u.getID())))
        throw new ApplicationException("Bei einer Splitbuchung haben die Teile eigene Kategorien. Ändern kannst du sie mit „Auf Kategorien aufteilen“.");
    new UmsatzAssign().handleAction(l.toArray(new Umsatz[0]));
    neu();
  }

  private static List<Paar> paare(Object o) throws ApplicationException
  {
    List<Paar> l = new ArrayList<>();
    for (Object x : o instanceof Object[] ? (Object[]) o : new Object[] { o })
      if (x instanceof Zeile && ((Zeile) x).paar != null)
        l.add(((Zeile) x).paar);
    if (l.isEmpty())
      throw new ApplicationException("Bitte mindestens eine Zeile markieren.");
    return l;
  }

  private void speichern(List<Paar> l) throws Exception
  {
    Datenbank.abrechnen(l);
    Automatik.nachziehen();
    Hilfe.meldung(l.size() == 1 ? "1 Abrechnung zugeordnet" : l.size() + " Abrechnungen zugeordnet");
    neu();
  }

  private void loesen(List<Paar> l) throws Exception
  {
    Datenbank.abrechnungLoesen(l);
    Automatik.nachziehen();
    Hilfe.meldung("Die Abbuchung zählt wieder als eigene Ausgabe");
    neu();
  }
}
