/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.swt.SWT;

import de.stefaktiv.hibiscus.haushalt.daten.Budget;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.DecimalInput;
import de.willuhn.jameica.gui.input.LabelInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.hbci.gui.input.UmsatzTypInput;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.hbci.server.UmsatzTypUtil;
import de.willuhn.jameica.hbci.server.UmsatzUtil;
import de.willuhn.util.ApplicationException;

/** Budgets je Kategorie. Unterkategorien zaehlen mit. */
public class Budgets extends AbstractView
{
  private static final DateTimeFormatter MONAT = DateTimeFormatter.ofPattern("LLLL uuuu", Locale.GERMAN);

  private final Map<String, UmsatzTyp> kategorien = new HashMap<>();
  private final Map<String, String> eltern = new HashMap<>();
  /** Summen je Kategorie-ID und Monat, Ausgaben positiv. */
  private final Map<String, Map<YearMonth, Double>> ausgaben = new HashMap<>();
  private YearMonth monat;

  /** Eine Zeile der Tabelle. */
  public static class Zeile
  {
    final Budget b;
    private final String kategorie;
    private final String zeitraum;
    final double ausgegeben;
    private final double erwartet;

    Zeile(Budget b, String kategorie, String zeitraum, double ausgegeben, double erwartet)
    {
      this.b = b;
      this.kategorie = kategorie;
      this.zeitraum = zeitraum;
      this.ausgegeben = ausgegeben;
      this.erwartet = erwartet;
    }

    public String getKategorie()
    {
      return kategorie;
    }

    public String getZeitraum()
    {
      return zeitraum;
    }

    public Double getBudget()
    {
      return b.betrag;
    }

    public Double getAusgegeben()
    {
      return ausgegeben;
    }

    public Double getRest()
    {
      return b.betrag - ausgegeben;
    }

    public String getAnteil()
    {
      return b.betrag <= 0 ? "" : Math.round(100 * ausgegeben / b.betrag) + " %";
    }

    public Double getErwartet()
    {
      return erwartet == 0 ? null : (Double) erwartet;
    }

    public String getHinweis()
    {
      return ueberschritten() ? "überschritten" : knapp() ? "reicht voraussichtlich nicht" : "";
    }

    boolean ueberschritten()
    {
      return ausgegeben > b.betrag + 0.005;
    }

    boolean knapp()
    {
      return ausgegeben + erwartet > b.betrag + 0.005;
    }
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Budgets");
    YearMonth jetzt = YearMonth.now();
    monat = getCurrentObject() instanceof YearMonth ? (YearMonth) getCurrentObject() : jetzt;
    laden();

    SimpleContainer c = new SimpleContainer(getParent());
    List<Monat> monate = new ArrayList<>();
    for (int i = 0; i < 36; ++i)
      monate.add(new Monat(jetzt.minusMonths(i)));
    SelectInput auswahl = new SelectInput(monate, new Monat(monat));
    auswahl.setName("Monat");
    auswahl.addListener(e -> {
      Object o = auswahl.getValue();
      if (e.type == SWT.Selection && o instanceof Monat && !((Monat) o).m.equals(monat))
        GUI.startView(Budgets.class, ((Monat) o).m);
    });
    c.addInput(auswahl);

    List<Budget> budgets = Datenbank.budgets();
    List<Zeile> zeilen = zeilen(budgets, jetzt);
    if (budgets.isEmpty())
      c.addText("Noch kein Budget angelegt. Wähle unten eine Kategorie und trage einen Betrag ein.", true);
    else
      c.addText(summe(zeilen, budgets), true);

    TablePart t = new TablePart(zeilen, null);
    t.addColumn("Kategorie", "kategorie");
    t.addColumn("Zeitraum", "zeitraum");
    t.addColumn("Budget", "budget", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Ausgegeben", "ausgegeben", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Verbraucht", "anteil", null, false, Column.ALIGN_RIGHT);
    t.addColumn("Rest", "rest", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Noch erwartet", "erwartet", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Hinweis", "hinweis");
    t.setMulti(false);
    t.setSummary(false);
    t.setFormatter(i -> {
      if (i != null && i.getData() instanceof Zeile)
        Hilfe.faerben(i, ((Zeile) i.getData()).knapp(), false);
    });
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Löschen...", x -> Hilfe.ausfuehren(() -> {
      Zeile z = (Zeile) x;
      if (!Hilfe.fragen("Budget für „" + z.kategorie + "“ löschen?"))
        return;
      Datenbank.loeschen(z.b);
      GUI.startView(Budgets.class, monat);
    }), "user-trash-full.png"));
    t.setContextMenu(m);
    t.paint(getParent());
    eingabe(new SimpleContainer(getParent()));
  }

  private void eingabe(SimpleContainer c) throws Exception
  {
    c.addHeadline("Budget anlegen oder ändern");
    UmsatzTypInput kat = new UmsatzTypInput(null, UmsatzTyp.TYP_AUSGABE);
    kat.setName("Kategorie");
    kat.setComment("");
    DecimalInput betrag = new DecimalInput(Double.NaN, Hilfe.format("0.00"));
    betrag.setName("Betrag");
    betrag.setComment("Euro");
    SelectInput art = new SelectInput(Arrays.asList("je Monat", "je Jahr"), "je Monat");
    art.setName("Zeitraum");
    LabelInput bisher = new LabelInput("");
    bisher.setName("Bisher");
    kat.addListener(e -> {
      try
      {
        UmsatzTyp u = (UmsatzTyp) kat.getValue();
        bisher.setValue(u == null ? "" : bisher(u.getID()));
      }
      catch (Exception x)
      {
        de.willuhn.logging.Logger.error("Haushalt: Durchschnitt nicht berechenbar", x);
      }
    });
    c.addInput(kat);
    c.addInput(bisher);
    c.addInput(betrag);
    c.addInput(art);
    ButtonArea b = new ButtonArea();
    b.addButton("Budget speichern", x -> Hilfe.ausfuehren(() -> {
      UmsatzTyp u = (UmsatzTyp) kat.getValue();
      if (u == null || u.getID() == null)
        throw new ApplicationException("Bitte eine Kategorie auswählen.");
      Budget n = new Budget();
      n.kategorieId = u.getID();
      n.betrag = Hilfe.zahl(betrag);
      n.jahr = "je Jahr".equals(art.getValue());
      if (n.betrag <= 0)
        throw new ApplicationException("Bitte einen Betrag größer als 0 eingeben.");
      Datenbank.speichern(n);
      Hilfe.meldung("Budget gespeichert");
      GUI.startView(Budgets.class, monat);
    }), null, true, "document-save.png");
    c.addButtonArea(b);
  }

  /** Eintrag der Monatsauswahl. */
  private static class Monat
  {
    private final YearMonth m;

    Monat(YearMonth m)
    {
      this.m = m;
    }

    @Override
    public boolean equals(Object o)
    {
      return o instanceof Monat && ((Monat) o).m.equals(m);
    }

    @Override
    public int hashCode()
    {
      return m.hashCode();
    }

    @Override
    public String toString()
    {
      return m.format(MONAT);
    }
  }

  // ---------------------------------------------------------------- Daten

  private void laden() throws Exception
  {
    DBIterator<UmsatzTyp> t = UmsatzTypUtil.getAll();
    while (t.hasNext())
    {
      UmsatzTyp u = t.next();
      kategorien.put(u.getID(), u);
      if (u.getParent() != null)
        eltern.put(u.getID(), ((UmsatzTyp) u.getParent()).getID());
    }
    // Ganzes Jahr fuer Jahresbudgets, zwoelf volle Monate davor fuer den Durchschnitt
    YearMonth ab = monat.minusMonths(12);
    DBIterator l = UmsatzUtil.getUmsaetze();
    l.addFilter("datum >= ?", java.sql.Date.valueOf(ab.atDay(1)));
    l.addFilter("datum <= ?", java.sql.Date.valueOf(monat.atEndOfMonth()));
    while (l.hasNext())
    {
      Umsatz u = (Umsatz) l.next();
      if (u.hasFlag(Umsatz.FLAG_NOTBOOKED))
        continue;
      UmsatzTyp typ = u.getUmsatzTyp();
      if (typ == null)
        continue;
      YearMonth m = YearMonth.from(new java.sql.Date(u.getDatum().getTime()).toLocalDate());
      ausgaben.computeIfAbsent(typ.getID(), x -> new HashMap<>()).merge(m, -u.getBetrag(), Double::sum);
    }
  }

  /** true, wenn die Kategorie die andere ist oder unter ihr liegt. */
  private boolean unter(String id, String oben)
  {
    Set<String> gesehen = new HashSet<>();
    for (String i = id; i != null && gesehen.add(i); i = eltern.get(i))
      if (i.equals(oben))
        return true;
    return false;
  }

  private double summe(String kategorie, YearMonth von, YearMonth bis)
  {
    double s = 0;
    for (Map.Entry<String, Map<YearMonth, Double>> e : ausgaben.entrySet())
      if (unter(e.getKey(), kategorie))
        for (Map.Entry<YearMonth, Double> x : e.getValue().entrySet())
          if (!x.getKey().isBefore(von) && !x.getKey().isAfter(bis))
            s += x.getValue();
    return s;
  }

  private String bisher(String kategorie)
  {
    double s = summe(kategorie, monat.minusMonths(12), monat.minusMonths(1));
    return "im Durchschnitt " + Hilfe.euro(s / 12) + " im Monat, " + Hilfe.euro(s) + " in den zwölf Monaten vor " + monat.format(MONAT);
  }

  private List<Zeile> zeilen(List<Budget> budgets, YearMonth jetzt) throws Exception
  {
    // Noch erwartete regelmaessige Zahlungen gibt es nur fuer den laufenden Zeitraum
    Map<Posten, String> kategorie = new HashMap<>();
    Zahlungen z = budgets.isEmpty() || !monat.equals(jetzt) ? null : new Zahlungen();
    if (z != null)
      for (Posten p : z.sichtbare())
      {
        UmsatzTyp t = p.betrag < 0 ? Zahlungen.kategorie(z.abgleich.ergebnis(p).letzte) : null;
        if (t != null)
          kategorie.put(p, t.getID());
      }
    List<Zeile> l = new ArrayList<>();
    for (Budget b : budgets)
    {
      UmsatzTyp t = kategorien.get(b.kategorieId);
      double s = summe(b.kategorieId, b.jahr ? YearMonth.of(monat.getYear(), 1) : monat, monat);
      double erwartet = 0;
      LocalDate ende = b.jahr ? LocalDate.of(monat.getYear(), 12, 31) : monat.atEndOfMonth();
      for (Map.Entry<Posten, String> e : kategorie.entrySet())
        if (unter(e.getValue(), b.kategorieId))
          erwartet -= z.abgleich.ergebnis(e.getKey()).offen(z.heute, ende);
      l.add(new Zeile(b, t == null ? "gelöschte Kategorie" : t.getPath(" / "), b.jahr ? "Jahr " + monat.getYear() : monat.format(MONAT), s, erwartet));
    }
    l.sort(Comparator.comparing((Zeile x) -> x.kategorie, String.CASE_INSENSITIVE_ORDER));
    return l;
  }

  /** Budgets unterhalb eines anderen Budgets zaehlen nicht doppelt. */
  private String summe(List<Zeile> zeilen, List<Budget> budgets)
  {
    List<String> teile = new ArrayList<>();
    for (boolean jahr : new boolean[] { false, true })
    {
      double soll = 0;
      double ist = 0;
      for (Zeile z : zeilen)
        if (z.b.jahr == jahr
            && budgets.stream().noneMatch(b -> b.jahr == jahr && b.id != z.b.id && unter(z.b.kategorieId, b.kategorieId)))
        {
          soll += z.b.betrag;
          ist += z.ausgegeben;
        }
      if (soll > 0)
        teile.add((jahr ? "Jahresbudgets " : "Monatsbudgets ") + "zusammen: " + Hilfe.euro(ist) + " von " + Hilfe.euro(soll) + " ausgegeben.");
    }
    return String.join("   ", teile);
  }
}
