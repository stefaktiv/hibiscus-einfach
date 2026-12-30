/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.rmi.RemoteException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.TabFolder;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Tarif;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehler;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehlerart;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbrauch;
import de.stefaktiv.hibiscus.haushalt.rechnung.Zeitraum;
import de.willuhn.datasource.rmi.ObjectNotFoundException;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.DecimalInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.hbci.gui.chart.BarChart;
import de.willuhn.jameica.hbci.gui.chart.ChartData;
import de.willuhn.jameica.hbci.gui.input.UmsatzTypInput;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/** Ein Zaehler mit Auswertung, Staenden, Preisen und Stammdaten. */
public class ZaehlerDetail extends AbstractView
{
  private static final DateTimeFormatter MONAT = DateTimeFormatter.ofPattern("MM/uuuu");
  private static int reiter = 0;
  private static int reiterZaehler = 0;

  private Zaehler z;
  private List<Stand> staende = Collections.emptyList();
  private List<Tarif> tarife = Collections.emptyList();
  private Verbrauch verbrauch;
  private UmsatzTyp kategorie;

  @Override
  public void bind() throws Exception
  {
    z = (Zaehler) getCurrentObject();
    if (z == null)
      z = new Zaehler();
    GUI.getView().setTitle(z.id == 0 ? "Neuer Zähler" : z.bezeichnung + (Hilfe.leer(z.nummer).isEmpty() ? "" : " (" + z.nummer + ")"));

    kategorie = kategorieLaden();
    TabFolder f = new TabFolder(getParent(), SWT.NONE);
    f.setLayoutData(new GridData(GridData.FILL_BOTH));
    if (z.id != 0)
    {
      staende = Datenbank.staende(z.id);
      tarife = Datenbank.tarife(z.id);
      verbrauch = new Verbrauch(staende, tarife, z.art);
      auswertung(new TabGroup(f, einspeisung() ? "Einspeisung und Vergütung" : "Verbrauch und Kosten", true));
      monate(new TabGroup(f, "Monate", true));
      staende(new TabGroup(f, "Zählerstände", true));
      preise(new TabGroup(f, "Preise und Abschläge", true));
    }
    stammdaten(new TabGroup(f, "Zähler bearbeiten", true));

    // Nach dem Speichern im selben Reiter bleiben
    if (z.id != 0 && z.id == reiterZaehler && reiter < f.getItemCount())
      f.setSelection(reiter);
    else if (z.id != 0 && staende.isEmpty())
      f.setSelection(2);
    f.addListener(SWT.Selection, e -> {
      reiter = f.getSelectionIndex();
      reiterZaehler = z.id;
    });
  }

  private boolean einspeisung()
  {
    return z.art == Zaehlerart.EINSPEISUNG;
  }

  /** Flaeche ueber die volle Breite. Hoehe 0 = restlicher Platz. */
  private static Composite bereich(TabGroup t, int hoehe)
  {
    Composite c = new Composite(t.getComposite(), SWT.NONE);
    GridLayout l = new GridLayout(1, false);
    l.marginWidth = 0;
    l.marginHeight = 0;
    c.setLayout(l);
    GridData d = new GridData(hoehe > 0 ? GridData.FILL_HORIZONTAL : GridData.FILL_BOTH);
    d.horizontalSpan = ((GridLayout) t.getComposite().getLayout()).numColumns;
    if (hoehe > 0)
      d.heightHint = hoehe;
    c.setLayoutData(d);
    return c;
  }

  private void neuLaden(int index)
  {
    reiter = index;
    reiterZaehler = z.id;
    GUI.startView(ZaehlerDetail.class, z);
  }

  private UmsatzTyp kategorieLaden() throws RemoteException
  {
    if (z.kategorieId == null)
      return null;
    try
    {
      return (UmsatzTyp) de.willuhn.jameica.hbci.Settings.getDBService().createObject(UmsatzTyp.class, z.kategorieId);
    }
    catch (ObjectNotFoundException e)
    {
      Logger.warn("Haushalt: Kategorie " + z.kategorieId + " gibt es nicht mehr");
      return null;
    }
  }

  // ---------------------------------------------------------------- Auswertung

  /** Eine Zeile in den Auswertungen. */
  public class Zeile
  {
    private final Zeitraum r;
    private final String name;
    private Double abschlaege;

    Zeile(Zeitraum r, String name)
    {
      this.r = r;
      this.name = name;
    }

    public Date getSortierung()
    {
      return Hilfe.date(r.von);
    }

    public String getZeitraum()
    {
      return name;
    }

    public String getVerbrauch()
    {
      return Hilfe.menge(r.verbrauch, z.einheit);
    }

    public String getKwh()
    {
      return r.kwh == null ? "" : Hilfe.menge(r.kwh, "kWh");
    }

    public String getKosten()
    {
      return Hilfe.euro(r.kosten);
    }

    public String getAbschlaege()
    {
      return Hilfe.euro(abschlaege);
    }

    public String getErgebnis()
    {
      if (abschlaege == null || r.kosten == null || !r.preiseVollstaendig || r.lueckenhaft())
        return "";
      double d = abschlaege - r.kosten;
      if (einspeisung())
        return (d <= 0 ? "noch offen " : "zu viel erhalten ") + Hilfe.euro(Math.abs(d));
      return (d < 0 ? "Nachzahlung " : "Guthaben ") + Hilfe.euro(Math.abs(d));
    }

    public String getHinweis()
    {
      List<String> l = new ArrayList<>();
      if (r.geschaetzt > 0)
        l.add("ab " + verbrauch.letzter().format(Hilfe.DATUM) + " geschätzt" + (r.vorjahr ? " (Vorjahr)" : " (Durchschnitt)"));
      if (r.lueckenhaft())
        l.add("nur " + (r.tage + r.geschaetzt) + " von " + r.laenge() + " Tagen bekannt");
      if (r.kosten != null && !r.preiseVollstaendig)
        l.add("Preis fehlt für einen Teil");
      return String.join(", ", l);
    }

    public Double getWert()
    {
      return r.verbrauch;
    }
  }

  private Double abschlaege(Zeitraum r) throws RemoteException
  {
    LocalDate morgen = LocalDate.now().plusDays(1);
    if (kategorie == null)
    {
      double d = verbrauch.abschlaege(r.von, r.bis);
      return d > 0 ? d : null;
    }
    // Gebuchte Zahlungen bis heute, danach die vereinbarten Abschlaege
    double summe = 0;
    LocalDate ende = r.bis.isBefore(morgen) ? r.bis : morgen;
    if (r.von.isBefore(ende))
      summe = (einspeisung() ? 1 : -1) * kategorie.getUmsatz(Hilfe.date(r.von), Hilfe.date(ende.minusDays(1)));
    if (morgen.isBefore(r.bis))
      summe += verbrauch.abschlaege(morgen.isAfter(r.von) ? morgen : r.von, r.bis);
    return summe;
  }

  private void auswertung(TabGroup t) throws Exception
  {
    if (staende.size() < 2)
    {
      t.addText("Für eine Auswertung sind mindestens zwei Zählerstände nötig.", true);
      return;
    }
    List<Zeile> zeilen = new ArrayList<>();
    for (Zeitraum r : verbrauch.jahre(z.abrechnungsmonat))
    {
      Zeile x = new Zeile(r, r.von.format(Hilfe.DATUM) + " bis " + r.bis.minusDays(1).format(Hilfe.DATUM));
      x.abschlaege = abschlaege(r);
      zeilen.add(x);
    }
    t.addHeadline("Abrechnungsjahre");
    TablePart p = new TablePart(zeilen, null);
    p.addColumn("Zeitraum", "zeitraum");
    p.addColumn(einspeisung() ? "Einspeisung" : "Verbrauch", "verbrauch", null, false, Column.ALIGN_RIGHT);
    if (z.art == Zaehlerart.GAS)
      p.addColumn("Verbrauch in kWh", "kwh", null, false, Column.ALIGN_RIGHT);
    p.addColumn(einspeisung() ? "Vergütung" : "Kosten", "kosten", null, false, Column.ALIGN_RIGHT);
    p.addColumn(kategorie == null ? "Abschläge" : einspeisung() ? "Erhalten" : "Zahlungen", "abschlaege", null, false, Column.ALIGN_RIGHT);
    p.addColumn("Ergebnis", "ergebnis", null, false, Column.ALIGN_RIGHT);
    p.addColumn("Hinweis", "hinweis");
    p.setSummary(false);
    Hilfe.festeReihenfolge(p);
    p.paint(bereich(t, 170));

    List<Zeile> monate = monatszeilen();
    final List<Zeile> letzte = new ArrayList<>(monate.subList(0, Math.min(13, monate.size())));
    Collections.reverse(letzte);
    BarChart chart = new BarChart();
    chart.setTitle((einspeisung() ? "Einspeisung" : "Verbrauch") + " je Monat" + (Hilfe.leer(z.einheit).isEmpty() ? "" : " in " + z.einheit));
    chart.addData(new ChartData()
    {
      @Override
      public List getData()
      {
        return letzte;
      }

      @Override
      public String getLabel()
      {
        return einspeisung() ? "Einspeisung" : "Verbrauch";
      }

      @Override
      public String getDataAttribute()
      {
        return "wert";
      }

      @Override
      public String getLabelAttribute()
      {
        return "zeitraum";
      }
    });
    chart.paint(bereich(t, 0));
  }

  private List<Zeile> monatszeilen()
  {
    List<Zeile> l = new ArrayList<>();
    for (Zeitraum r : verbrauch.monate())
      l.add(new Zeile(r, r.von.format(MONAT)));
    return l;
  }

  private void monate(TabGroup t) throws Exception
  {
    TablePart p = new TablePart(monatszeilen(), null);
    p.addColumn("Monat", "zeitraum");
    p.addColumn(einspeisung() ? "Einspeisung" : "Verbrauch", "verbrauch", null, false, Column.ALIGN_RIGHT);
    if (z.art == Zaehlerart.GAS)
      p.addColumn("Verbrauch in kWh", "kwh", null, false, Column.ALIGN_RIGHT);
    p.addColumn(einspeisung() ? "Vergütung" : "Kosten mit Grundpreis", "kosten", null, false, Column.ALIGN_RIGHT);
    p.addColumn("Hinweis", "hinweis");
    Hilfe.festeReihenfolge(p);
    p.setSummary(false);
    p.paint(bereich(t, 0));
  }

  // ---------------------------------------------------------------- Staende

  /** Tabellenzeile fuer einen Stand. */
  public static class StandZeile
  {
    final Stand s;

    StandZeile(Stand s)
    {
      this.s = s;
    }

    public Date getDatum()
    {
      return Hilfe.date(s.datum);
    }

    public String getStand()
    {
      return Hilfe.stand(s.stand);
    }

    public String getWechsel()
    {
      return s.wechsel ? "neuer Zähler" : "";
    }

    public String getNotiz()
    {
      return s.notiz;
    }
  }

  private Stand bearbeiteterStand = new Stand();

  private void staende(TabGroup t) throws Exception
  {
    DateInput datum = new DateInput(new Date());
    datum.setName("Abgelesen am");
    DecimalInput stand = new DecimalInput(Double.NaN, Hilfe.format("0.###"));
    stand.setName("Zählerstand");
    stand.setComment(Hilfe.leer(z.einheit));
    CheckboxInput wechsel = new CheckboxInput(false);
    wechsel.setName("Neuer Zähler: Dies ist der Anfangsstand nach einem Tausch");
    TextInput notiz = new TextInput(null, 1000);
    notiz.setName("Notiz");
    t.addInput(datum);
    t.addInput(stand);
    t.addInput(wechsel);
    t.addInput(notiz);

    ButtonArea b = new ButtonArea();
    b.addButton("Aus Datei einlesen...", x -> Hilfe.ausfuehren(this::importieren), null, false, "document-open.png");
    b.addButton("Stand speichern", x -> Hilfe.ausfuehren(() -> {
      if (stand.getValue() == null || Double.isNaN(((Number) stand.getValue()).doubleValue()))
        throw new ApplicationException("Bitte einen Zählerstand eingeben.");
      Stand s = new Stand(Hilfe.datum(datum), Hilfe.zahl(stand), Boolean.TRUE.equals(wechsel.getValue()));
      s.id = bearbeiteterStand.id;
      s.zaehlerId = z.id;
      s.notiz = Hilfe.text(notiz);
      String fehler = Verbrauch.pruefen(staende, s);
      if (fehler != null)
        throw new ApplicationException(fehler);
      if (Verbrauch.auffaellig(staende, s) && !Hilfe.fragen("Der Verbrauch wäre mehr als fünfmal so hoch wie bisher. Trotzdem speichern?"))
        return;
      Datenbank.speichern(List.of(s));
      Hilfe.meldung("Zählerstand gespeichert");
      neuLaden(2);
    }), null, true, "document-save.png");
    t.addButtonArea(b);
    t.addText("Doppelklick auf eine Zeile übernimmt den Stand zum Ändern in die Felder oben. Beim Zählertausch zwei Stände "
        + "mit demselben Datum eintragen: erst den Endstand, dann den Anfangsstand mit Häkchen.", true);

    List<StandZeile> zeilen = new ArrayList<>();
    for (Stand s : staende)
      zeilen.add(0, new StandZeile(s));
    TablePart p = new TablePart(zeilen, c -> {
      if (!(c instanceof StandZeile))
        return;
      bearbeiteterStand = ((StandZeile) c).s;
      datum.setValue(Hilfe.date(bearbeiteterStand.datum));
      stand.setValue(bearbeiteterStand.stand);
      wechsel.setValue(bearbeiteterStand.wechsel);
      notiz.setValue(Hilfe.leer(bearbeiteterStand.notiz));
    });
    p.addColumn("Datum", "datum", new DateFormatter());
    p.addColumn("Stand", "stand", null, false, Column.ALIGN_RIGHT);
    p.addColumn("Zählertausch", "wechsel");
    p.addColumn("Notiz", "notiz");
    Hilfe.festeReihenfolge(p);
    p.setMulti(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Löschen...", c -> Hilfe.ausfuehren(() -> {
      Stand s = ((StandZeile) c).s;
      if (!Hilfe.fragen("Zählerstand vom " + s.datum.format(Hilfe.DATUM) + " löschen?"))
        return;
      Datenbank.loeschen(s);
      neuLaden(2);
    }), "user-trash-full.png"));
    p.setContextMenu(m);
    p.paint(bereich(t, 0));
  }

  private void importieren() throws Exception
  {
    FileDialog d = new FileDialog(GUI.getShell(), SWT.OPEN);
    d.setFilterExtensions(new String[] { "*.csv;*.txt;*.xlsx", "*.*" });
    String datei = d.open();
    if (datei == null)
      return;
    try
    {
      importieren(datei);
    }
    catch (ApplicationException e)
    {
      // Als Fenster, weil die Statuszeile lange Texte abschneidet
      Application.getCallback().notifyUser(e.getMessage());
    }
  }

  private void importieren(String datei) throws Exception
  {
    if (Einlesen.inZaehler(datei, z))
      neuLaden(2);
  }

  // ---------------------------------------------------------------- Preise

  /** Tabellenzeile fuer Preise. */
  public class TarifZeile
  {
    final Tarif t;

    TarifZeile(Tarif t)
    {
      this.t = t;
    }

    public Date getAb()
    {
      return Hilfe.date(t.ab);
    }

    public String getArbeitspreis()
    {
      return Hilfe.format("#,##0.00##").format(t.arbeitspreis * 100) + " Cent je " + preisEinheit();
    }

    public String getGrundpreis()
    {
      return Hilfe.euro(t.grundpreis);
    }

    public String getAbschlag()
    {
      return Hilfe.euro(t.abschlag);
    }

    public String getUmrechnung()
    {
      return t.brennwert <= 0 || t.zustandszahl <= 0 ? "fehlt"
          : Hilfe.format("0.####").format(t.brennwert) + " × " + Hilfe.format("0.####").format(t.zustandszahl);
    }
  }

  private String preisEinheit()
  {
    return z.art == Zaehlerart.GAS ? "kWh" : Hilfe.leer(z.einheit).isEmpty() ? "Einheit" : z.einheit;
  }

  private Tarif bearbeiteterTarif = new Tarif();

  private void preise(TabGroup t) throws Exception
  {
    boolean gas = z.art == Zaehlerart.GAS;
    Tarif alt = tarife.isEmpty() ? new Tarif() : tarife.get(tarife.size() - 1);
    DateInput ab = new DateInput(tarife.isEmpty() && !staende.isEmpty() ? Hilfe.date(staende.get(0).datum) : new Date());
    ab.setName("Gültig ab");
    DecimalInput arbeit = feld(einspeisung() ? "Vergütung" : "Arbeitspreis", "Cent je " + preisEinheit() + ", brutto", 0, "0.####");
    DecimalInput grund = feld("Grundpreis", "Euro im Jahr, brutto", 0, "0.00");
    DecimalInput abschlag = feld("Abschlag", "Euro im Monat", 0, "0.00");
    // Brennwert und Zustandszahl aendern sich selten, daher die letzten Werte vorschlagen
    DecimalInput brennwert = feld("Brennwert", "kWh je m³, steht auf der Gasrechnung", alt.brennwert, "0.#####");
    DecimalInput zustand = feld("Zustandszahl", "steht auf der Gasrechnung, meist etwas unter 1", alt.zustandszahl, "0.#####");
    t.addInput(ab);
    t.addInput(arbeit);
    t.addInput(grund);
    t.addInput(abschlag);
    if (gas)
    {
      t.addInput(brennwert);
      t.addInput(zustand);
    }

    ButtonArea b = new ButtonArea();
    b.addButton("Preise speichern", x -> Hilfe.ausfuehren(() -> {
      Tarif n = new Tarif();
      n.id = bearbeiteterTarif.id;
      n.zaehlerId = z.id;
      n.ab = Hilfe.datum(ab);
      n.arbeitspreis = Hilfe.zahl(arbeit) / 100;
      n.grundpreis = Hilfe.zahl(grund);
      n.abschlag = Hilfe.zahl(abschlag);
      n.brennwert = gas ? Hilfe.zahl(brennwert) : 0;
      n.zustandszahl = gas ? Hilfe.zahl(zustand) : 0;
      if (n.arbeitspreis < 0 || n.grundpreis < 0 || n.abschlag < 0 || n.brennwert < 0 || n.zustandszahl < 0)
        throw new ApplicationException("Die Werte dürfen nicht negativ sein.");
      if (tarife.stream().anyMatch(x2 -> x2.id != n.id && x2.ab.equals(n.ab)))
        throw new ApplicationException("Ab diesem Tag gibt es schon Preise.");
      Datenbank.speichern(n);
      Hilfe.meldung("Preise gespeichert");
      neuLaden(3);
    }), null, true, "document-save.png");
    t.addButtonArea(b);
    t.addText("Bei jeder Preisänderung einen neuen Eintrag anlegen. Doppelklick übernimmt einen Eintrag zum Ändern.", true);

    List<TarifZeile> zeilen = new ArrayList<>();
    for (Tarif x : tarife)
      zeilen.add(0, new TarifZeile(x));
    TablePart p = new TablePart(zeilen, c -> {
      if (!(c instanceof TarifZeile))
        return;
      Tarif x = ((TarifZeile) c).t;
      bearbeiteterTarif = x;
      ab.setValue(Hilfe.date(x.ab));
      arbeit.setValue(x.arbeitspreis * 100);
      grund.setValue(x.grundpreis);
      abschlag.setValue(x.abschlag);
      if (gas)
      {
        brennwert.setValue(x.brennwert);
        zustand.setValue(x.zustandszahl);
      }
    });
    p.addColumn("Gültig ab", "ab", new DateFormatter());
    p.addColumn(einspeisung() ? "Vergütung" : "Arbeitspreis", "arbeitspreis", null, false, Column.ALIGN_RIGHT);
    p.addColumn("Grundpreis im Jahr", "grundpreis", null, false, Column.ALIGN_RIGHT);
    p.addColumn("Abschlag im Monat", "abschlag", null, false, Column.ALIGN_RIGHT);
    if (gas)
      p.addColumn("Brennwert × Zustandszahl", "umrechnung", null, false, Column.ALIGN_RIGHT);
    Hilfe.festeReihenfolge(p);
    p.setSummary(false);
    p.setMulti(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Löschen...", c -> Hilfe.ausfuehren(() -> {
      Tarif x = ((TarifZeile) c).t;
      if (!Hilfe.fragen("Preise ab " + x.ab.format(Hilfe.DATUM) + " löschen?"))
        return;
      Datenbank.loeschen(x);
      neuLaden(3);
    }), "user-trash-full.png"));
    p.setContextMenu(m);
    p.paint(bereich(t, 0));
  }

  private static DecimalInput feld(String name, String kommentar, double wert, String format)
  {
    DecimalInput i = new DecimalInput(wert > 0 ? wert : Double.NaN, Hilfe.format(format));
    i.setName(name);
    i.setComment(kommentar);
    return i;
  }

  // ---------------------------------------------------------------- Stammdaten

  private void stammdaten(TabGroup t) throws Exception
  {
    TextInput name = new TextInput(z.bezeichnung, 100, "z. B. Strom Haus");
    name.setName("Bezeichnung");
    name.setMandatory(true);
    SelectInput art = new SelectInput(Arrays.asList(Zaehlerart.values()), z.art);
    art.setName("Art");
    TextInput einheit = new TextInput(z.einheit, 20);
    einheit.setName("Einheit des Zählers");
    art.addListener(e -> {
      if (e.type == SWT.Selection)
        einheit.setValue(((Zaehlerart) art.getValue()).getEinheit());
    });
    TextInput nummer = new TextInput(z.nummer, 100);
    nummer.setName("Zählernummer");
    List<String> namen = new ArrayList<>();
    for (java.time.Month m : java.time.Month.values())
      namen.add(m.getDisplayName(TextStyle.FULL, Locale.GERMAN));
    SelectInput monat = new SelectInput(namen, namen.get(z.abrechnungsmonat - 1));
    monat.setName("Abrechnungsjahr beginnt im");
    UmsatzTypInput kat = new UmsatzTypInput(kategorie, z.id == 0 ? UmsatzTyp.TYP_EGAL : einspeisung() ? UmsatzTyp.TYP_EINNAHME : UmsatzTyp.TYP_AUSGABE);
    kat.setName("Hibiscus-Kategorie der Abschläge");
    kat.setComment("");
    CheckboxInput aktiv = new CheckboxInput(z.aktiv);
    aktiv.setName("Zähler ist in Betrieb");
    TextInput notiz = new TextInput(z.notiz, 1000);
    notiz.setName("Notiz");
    t.addInput(name);
    t.addInput(art);
    t.addInput(einheit);
    t.addInput(nummer);
    t.addInput(monat);
    t.addInput(kat);
    t.addInput(notiz);
    t.addInput(aktiv);
    t.addText("Mit einer Kategorie vergleicht das Plugin die " + (einspeisung() ? "Vergütung" : "Kosten") + " mit deinen wirklich gebuchten Zahlungen. "
        + "Ohne Kategorie rechnet es mit den eingetragenen Abschlägen.", true);

    ButtonArea b = new ButtonArea();
    b.addButton("Speichern", x -> Hilfe.ausfuehren(() -> {
      z.bezeichnung = Hilfe.text(name);
      z.art = (Zaehlerart) art.getValue();
      z.einheit = Hilfe.text(einheit);
      z.nummer = Hilfe.text(nummer);
      z.abrechnungsmonat = namen.indexOf(monat.getValue()) + 1;
      UmsatzTyp u = (UmsatzTyp) kat.getValue();
      z.kategorieId = u == null ? null : u.getID();
      z.aktiv = Boolean.TRUE.equals(aktiv.getValue());
      z.notiz = Hilfe.text(notiz);
      boolean neu = z.id == 0;
      Datenbank.speichern(z);
      Hilfe.meldung("Zähler gespeichert");
      neuLaden(neu ? 2 : 4);
    }), null, true, "document-save.png");
    t.addButtonArea(b);
  }
}
