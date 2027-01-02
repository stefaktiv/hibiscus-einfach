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
import de.stefaktiv.hibiscus.haushalt.daten.Verknuepfungen;
import de.stefaktiv.hibiscus.haushalt.paypal.Zugang;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.LabelGroup;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.util.ApplicationException;

/** Zahlungen ueber PayPal und die passenden Abbuchungen vom Girokonto. */
public class Verknuepfen extends AbstractView
{
  private static final String NEU = "Vorschläge";
  private static final String OFFEN = "Abbuchungen ohne passende Zahlung";
  private static final String FERTIG = "Verknüpft";
  private static final String ALLE = "Alle Konten";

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

    public String getAbbuchung()
    {
      return b.zweck.replaceAll("\\s+", " ");
    }

    public Date getGezahlt()
    {
      return paar == null ? null : Hilfe.date(paar.zahlungen.get(0).datum);
    }

    public String getZahlung()
    {
      return paar == null ? "" : paar.zahlungen.stream().map(x -> x.name + ": " + x.zweck.replaceAll("\\s+", " ")).collect(Collectors.joining("; "));
    }

    public String getArt()
    {
      return paar == null ? "" : Hilfe.leer(paar.zahlungen.get(0).art);
    }

    public String getEinzahlung()
    {
      return paar == null ? "" : paar.einzahlung == null ? "nein" : "ja";
    }

    public String getHinweis()
    {
      return hinweis;
    }
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("PayPal-Zahlungen verknüpfen");
    String zeigen = getCurrentObject() instanceof String ? (String) getCurrentObject() : NEU;
    LabelGroup g = new LabelGroup(getParent(), "Dieselbe Zahlung auf zwei Konten");
    if (Verknuepfungen.dienste().isEmpty())
    {
      g.addText("Es gibt noch kein PayPal-Konto. Anlegen kannst du es unter „PayPal einrichten“.", true);
      return;
    }
    Verbund v = Verknuepfungen.suchen(LocalDate.of(1900, 1, 1));
    Verknuepfungen da = Verknuepfungen.lesen();
    List<Paar> fertig = da.paare.values().stream().distinct().collect(Collectors.toList());
    long sicher = v.paare.stream().filter(x -> x.sicher).count();
    g.addText("Was du mit PayPal bezahlst, steht im PayPal-Konto und noch einmal als Abbuchung auf dem Girokonto. Verknüpft zählt beides nur einmal: "
        + "mit der Kategorie der Abbuchung oder, wenn sie keine hat, mit der Kategorie der PayPal-Zahlung. Die andere Seite bekommt in Hibiscus die Kategorie „"
        + Verknuepfungen.NAME + "“. Eine Kategorie, die schon da ist, bleibt.", true);
    g.addText("Vorschläge: " + v.paare.size() + ", davon sicher: " + sicher + ". Abbuchungen ohne passende Zahlung: " + v.offen.size()
        + ". Schon verknüpft: " + fertig.size() + ".", true);
    CheckboxInput auto = new CheckboxInput(Verknuepfungen.automatisch());
    auto.addListener(e -> Verknuepfungen.automatisch(Boolean.TRUE.equals(auto.getValue())));
    g.addCheckbox(auto, "Nach jedem Abruf automatisch verknüpfen, was sicher ist");
    List<Object> konten = new ArrayList<>();
    konten.add(ALLE);
    Object gewaehlt = ALLE;
    for (Konto k : KontoUtil.getKonten(KontoFilter.ALL))
    {
      if (Zugang.zustaendig(k))
        continue;
      konten.add(k);
      if (Integer.valueOf(k.getID()).equals(Verknuepfungen.abbuchungskonto()))
        gewaehlt = k;
    }
    SelectInput konto = new SelectInput(konten, gewaehlt)
    {
      @Override
      protected String format(Object o)
      {
        try
        {
          return o instanceof Konto ? Startseite.name((Konto) o) + " (" + ((Konto) o).getKontonummer() + ")" : ALLE;
        }
        catch (Exception e)
        {
          return "";
        }
      }
    };
    Object vorher = gewaehlt;
    konto.addListener(e -> WisoAnsicht.starten(y -> Hilfe.ausfuehren(() -> {
      Object o = konto.getValue();
      if (o == null || o == vorher)
        return;
      Verknuepfungen.abbuchungskonto(o instanceof Konto ? (Konto) o : null);
      GUI.startView(Verknuepfen.class, zeigen);
    })));
    g.addLabelPair("PayPal bucht ab von", konto);
    SelectInput wahl = new SelectInput(List.of(NEU, OFFEN, FERTIG), zeigen);
    wahl.addListener(e -> {
      if (wahl.getValue() != null && !wahl.getValue().equals(zeigen))
        GUI.startView(Verknuepfen.class, wahl.getValue());
    });
    g.addLabelPair("Anzeigen", wahl);

    List<Zeile> zeilen = new ArrayList<>();
    if (zeigen.equals(NEU))
      for (Paar x : v.paare)
        zeilen.add(new Zeile(x, x.abbuchung, x.grund));
    else if (zeigen.equals(OFFEN))
      for (Buchung b : v.offen)
        zeilen.add(new Zeile(null, b, "keine oder mehrere Zahlungen möglich"));
    else
      for (Paar x : fertig)
        zeilen.add(new Zeile(x, x.abbuchung, da.still.contains(x.abbuchung.id) ? "es zählt die PayPal-Zahlung" : "es zählt die Abbuchung"));
    zeilen.sort((a, b) -> b.b.datum.compareTo(a.b.datum));

    TablePart t = new TablePart(zeilen, null);
    t.addColumn("Abbuchung", "datum", new DateFormatter());
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Hinweis", "hinweis");
    t.addColumn("Gezahlt", "gezahlt", new DateFormatter());
    t.addColumn("Zahlung bei PayPal", "zahlung");
    t.addColumn("Art bei PayPal", "art");
    t.addColumn("Text der Abbuchung", "abbuchung");
    t.addColumn("Einzahlung bei PayPal", "einzahlung");
    t.setMulti(true);
    ContextMenu m = new ContextMenu();
    if (zeigen.equals(NEU))
    {
      m.addItem(new CheckedContextMenuItem("Verknüpfen", x -> Hilfe.ausfuehren(() -> speichern(paare(x), zeigen)), "list-add.png"));
      m.addItem(new CheckedContextMenuItem("Gehört nicht zusammen", x -> Hilfe.ausfuehren(() -> loesen(paare(x), zeigen)), "list-remove.png"));
    }
    else if (zeigen.equals(FERTIG))
      m.addItem(new CheckedContextMenuItem("Verknüpfung lösen", x -> Hilfe.ausfuehren(() -> loesen(paare(x), zeigen)), "list-remove.png"));
    t.setContextMenu(m);
    t.paint(getParent());

    ButtonArea b = new ButtonArea();
    if (zeigen.equals(NEU) && !zeilen.isEmpty())
    {
      b.addButton("Markierte verknüpfen", x -> Hilfe.ausfuehren(() -> speichern(paare(t.getSelection()), zeigen)), null, false, "list-add.png");
      if (sicher > 0)
        b.addButton("Alle sicheren verknüpfen (" + sicher + ")",
            x -> Hilfe.ausfuehren(() -> speichern(v.paare.stream().filter(y -> y.sicher).collect(Collectors.toList()), zeigen)), null, true, "document-save.png");
    }
    b.paint(getParent());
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

  private static void speichern(List<Paar> l, String zeigen) throws Exception
  {
    Datenbank.verknuepfen(l);
    Automatik.nachziehen();
    Hilfe.meldung(l.size() == 1 ? "1 Zahlung verknüpft" : l.size() + " Zahlungen verknüpft");
    GUI.startView(Verknuepfen.class, zeigen);
  }

  private static void loesen(List<Paar> l, String zeigen) throws Exception
  {
    Datenbank.verbundLoesen(l);
    Automatik.nachziehen();
    Hilfe.meldung("Gilt nicht mehr als dieselbe Zahlung");
    GUI.startView(Verknuepfen.class, zeigen);
  }

  /** Aus dem Kontextmenue der Umsatzliste. */
  static void vonHand(List<Integer> ids) throws Exception
  {
    Map<Integer, Paar> da = Verknuepfungen.lesen().paare;
    for (int id : ids)
      if (da.containsKey(id))
        throw new ApplicationException("Eine der markierten Buchungen ist schon verknüpft.");
    List<Buchung> l = Datenbank.buchungen(LocalDate.of(1900, 1, 1));
    l.removeIf(b -> !ids.contains(b.id));
    Datenbank.verknuepfen(List.of(Verbund.vonHand(l, Verknuepfungen.dienste())));
    Automatik.nachziehen();
    Hilfe.meldung("Verknüpft");
  }

  static void loesen(List<Integer> ids) throws Exception
  {
    Map<Integer, Paar> da = Verknuepfungen.lesen().paare;
    List<Paar> l = ids.stream().map(da::get).filter(x -> x != null).distinct().collect(Collectors.toList());
    if (l.isEmpty())
      throw new ApplicationException("Diese Buchung ist nicht verknüpft.");
    Datenbank.verbundLoesen(l);
    Automatik.nachziehen();
    Hilfe.meldung("Verknüpfung gelöst");
  }
}
