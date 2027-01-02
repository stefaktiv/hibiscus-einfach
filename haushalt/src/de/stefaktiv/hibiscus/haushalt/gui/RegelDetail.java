/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.TabFolder;

import de.stefaktiv.hibiscus.haushalt.Automatik;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Regel;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.DecimalInput;
import de.willuhn.jameica.gui.input.Input;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.TabGroup;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.input.UmsatzTypInput;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.util.ApplicationException;

/** Regel anlegen oder aendern. */
public class RegelDetail extends AbstractView
{
  private static final String FEST = "fester Betrag";
  private static final String REST = "der Rest";

  /** Zeile der Tabelle. */
  public static class Zeile
  {
    final Teil t;
    private final String kategorie;

    Zeile(Teil t, String kategorie)
    {
      this.t = t;
      this.kategorie = kategorie;
    }

    public String getKategorie()
    {
      return kategorie;
    }

    public String getBetrag()
    {
      return t.rest ? "der Rest" : Hilfe.euro(t.cent / 100.0);
    }

    public String getNotiz()
    {
      return t.notiz;
    }
  }

  /** Eintrag der Kontoauswahl. */
  private static class Wahl
  {
    private final Integer id;
    private final String name;

    Wahl(Integer id, String name)
    {
      this.id = id;
      this.name = name;
    }

    @Override
    public boolean equals(Object o)
    {
      return o instanceof Wahl && java.util.Objects.equals(((Wahl) o).id, id);
    }

    @Override
    public int hashCode()
    {
      return java.util.Objects.hashCode(id);
    }

    @Override
    public String toString()
    {
      return name;
    }
  }

  /** Regel, bei der gerade ein Teil geaendert wird. */
  private static class Bearbeiten
  {
    private final Regel r;
    private final Teil t;

    Bearbeiten(Regel r, Teil t)
    {
      this.r = r;
      this.t = t;
    }
  }

  private Regel r;
  /** Teil im Formular oder null fuer einen neuen. */
  private Teil alt;
  private TextInput bezeichnung;
  private TextInput name;
  private TextInput iban;
  private TextInput glaeubiger;
  private TextInput mandat;
  private TextInput suchtext;
  private SelectInput konto;
  private DateInput ab;
  private CheckboxInput aktiv;

  static String text(Regel r, Map<String, String> namen)
  {
    List<String> l = new ArrayList<>();
    for (Teil t : r.teile)
      l.add(namen.getOrDefault(t.kategorieId, "(ohne Kategorie)") + " " + (t.rest ? "Rest" : Hilfe.euro(t.cent / 100.0)));
    return String.join(", ", l);
  }

  @Override
  public void bind() throws Exception
  {
    if (getCurrentObject() instanceof Bearbeiten)
    {
      r = ((Bearbeiten) getCurrentObject()).r;
      alt = ((Bearbeiten) getCurrentObject()).t;
    }
    else
      r = getCurrentObject() instanceof Regel ? (Regel) getCurrentObject() : new Regel();
    GUI.getView().setTitle(r.id == 0 ? "Neue Regel zum Aufteilen" : "Regel: " + r.bezeichnung);
    bezeichnung = text("Bezeichnung", r.bezeichnung, 100);
    name = text("Name enthält", r.name, 255);
    suchtext = text("Zweck enthält", r.suchtext, 255);
    iban = text("IBAN", r.iban, 50);
    glaeubiger = text("Gläubiger-ID", r.glaeubiger, 50);
    mandat = text("Mandat", r.mandat, 100);
    List<Wahl> wahl = new ArrayList<>();
    wahl.add(new Wahl(null, "alle Konten"));
    DBIterator<?> i = Settings.getDBService().createList(Konto.class);
    while (i.hasNext())
    {
      Konto k = (Konto) i.next();
      wahl.add(new Wahl(Integer.valueOf(k.getID()), k.getLongName()));
    }
    konto = new SelectInput(wahl, new Wahl(r.kontoId, null));
    konto.setName("Konto");
    ab = new DateInput(Hilfe.date(r.ab));
    ab.setName("Gilt ab");
    aktiv = new CheckboxInput(r.aktiv);
    aktiv.setName("Regel ist eingeschaltet");

    TabFolder f = new TabFolder(getParent(), SWT.NONE);
    f.setLayoutData(new GridData(GridData.FILL_BOTH));
    TabGroup wer = new TabGroup(f, "1. Welche Umsätze?", true);
    TabGroup was = new TabGroup(f, "2. Wie aufteilen?", true);
    wer.addText("Alle ausgefüllten Felder müssen passen. Mindestens eines von Name, Zweck, IBAN, Gläubiger-ID und Mandat ist nötig.", true);
    for (Input x : new Input[] { bezeichnung, name, suchtext, iban, glaeubiger, mandat, konto, ab, aktiv })
      wer.addInput(x);

    Map<String, String> namen = Aufteilen.namen();
    List<Zeile> zeilen = new ArrayList<>();
    for (Teil t : r.teile)
      zeilen.add(new Zeile(t, namen.getOrDefault(t.kategorieId, "(ohne Kategorie)")));
    TablePart t = new TablePart(zeilen, x -> Hilfe.ausfuehren(() -> bearbeiten((Zeile) x)));
    t.addColumn("Kategorie", "kategorie");
    t.addColumn("Betrag", "betrag", null, false, Column.ALIGN_RIGHT);
    t.addColumn("Notiz", "notiz");
    t.setMulti(false);
    t.setSummary(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Bearbeiten...", x -> Hilfe.ausfuehren(() -> bearbeiten((Zeile) x)), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Entfernen", x -> Hilfe.ausfuehren(() -> {
      lesen();
      r.teile.remove(((Zeile) x).t);
      GUI.startView(RegelDetail.class, r);
    }), "user-trash-full.png"));
    t.setContextMenu(m);
    t.paint(Hilfe.bereich(was, 0));
    teil(was);
    f.setSelection(r.teile.isEmpty() ? 0 : 1);

    ButtonArea b = new ButtonArea();
    b.addButton("Testen", x -> Hilfe.ausfuehren(this::testen), null, false, "view-refresh.png");
    b.addButton("Regel speichern", x -> Hilfe.ausfuehren(this::speichern), null, alt == null && r.teile.size() > 1, "document-save.png");
    b.paint(getParent());
  }

  private static TextInput text(String titel, String wert, int laenge)
  {
    TextInput t = new TextInput(wert, laenge);
    t.setName(titel);
    return t;
  }

  private void bearbeiten(Zeile z) throws Exception
  {
    lesen();
    GUI.startView(RegelDetail.class, new Bearbeiten(r, z.t));
  }

  private void teil(TabGroup c) throws Exception
  {
    boolean einnahme = summe() > 0;
    long summe = Math.abs(summe());
    c.addHeadline((alt == null ? "Teil hinzufügen" : "Teil ändern") + (summe == 0 ? "" : ", bisher zusammen " + Hilfe.euro(summe / 100.0)));
    UmsatzTypInput kat = new UmsatzTypInput(alt == null ? null : Aufteilen.kategorie(alt.kategorieId), UmsatzTyp.TYP_EGAL);
    kat.setName("Kategorie");
    kat.setComment("");
    SelectInput art = new SelectInput(Arrays.asList(FEST, REST), alt != null && alt.rest ? REST : FEST);
    art.setName("Anteil");
    art.setComment("gleicht mit „der Rest“ Änderungen aus");
    DecimalInput betrag = new DecimalInput(alt == null || alt.rest ? Double.NaN : (einnahme ? 1 : -1) * alt.cent / 100.0, Hilfe.format("0.00"));
    betrag.setName("Betrag");
    betrag.setComment("Euro. Mit Minus für einen Abzug");
    SelectInput richtung = new SelectInput(Arrays.asList("Abbuchung", "Gutschrift"), einnahme ? "Gutschrift" : "Abbuchung");
    richtung.setName("Umsatz ist eine");
    c.addInput(kat);
    c.addInput(art);
    TextInput notiz = text("Notiz", alt == null ? null : alt.notiz, 1000);
    c.addInput(betrag);
    c.addInput(notiz);
    if (summe == 0)
      c.addInput(richtung);
    ButtonArea b = new ButtonArea();
    b.addButton(alt == null ? "Hinzufügen" : "Ändern", x -> Hilfe.ausfuehren(() -> {
      lesen();
      UmsatzTyp u = (UmsatzTyp) kat.getValue();
      boolean rest = REST.equals(art.getValue());
      boolean plus = summe == 0 ? "Gutschrift".equals(richtung.getValue()) : einnahme;
      long cent = rest ? 0 : Math.round(Hilfe.zahl(betrag) * 100) * (plus ? 1 : -1);
      if (u == null || u.getID() == null)
        throw new ApplicationException("Bitte eine Kategorie auswählen.");
      if (!rest && cent == 0)
        throw new ApplicationException("Bitte einen Betrag eingeben.");
      if (rest && r.teile.stream().anyMatch(t -> t.rest && t != alt))
        throw new ApplicationException("Den Rest kann nur ein Teil aufnehmen.");
      Teil t = new Teil(cent, u.getID(), Hilfe.text(notiz));
      t.rest = rest;
      if (alt == null)
        r.teile.add(t);
      else
        r.teile.set(r.teile.indexOf(alt), t);
      GUI.startView(RegelDetail.class, r);
    }), null, alt != null || r.teile.size() < 2, "list-add.png");
    c.addButtonArea(b);
  }

  private long summe()
  {
    return r.teile.stream().mapToLong(t -> t.cent).sum();
  }

  /** Uebernimmt die Eingaben in die Regel. */
  private void lesen() throws Exception
  {
    r.bezeichnung = Hilfe.text(bezeichnung);
    r.name = Hilfe.text(name);
    r.suchtext = Hilfe.text(suchtext);
    r.iban = Hilfe.text(iban);
    r.glaeubiger = Hilfe.text(glaeubiger);
    r.mandat = Hilfe.text(mandat);
    r.kontoId = ((Wahl) konto.getValue()).id;
    r.ab = Hilfe.datum(ab);
    r.aktiv = (Boolean) aktiv.getValue();
  }

  private void pruefen() throws Exception
  {
    lesen();
    if (!Regelwerk.bestimmt(r))
      throw new ApplicationException("Bitte mindestens Name, Zweck, IBAN, Gläubiger-ID oder Mandat ausfüllen.");
    if (r.teile.size() < 2)
      throw new ApplicationException("Bitte mindestens zwei Teile eintragen.");
    if (summe() == 0)
      throw new ApplicationException("Bitte mindestens einen festen Betrag eintragen, der nicht wieder abgezogen wird.");
  }

  private void testen() throws Exception
  {
    pruefen();
    boolean an = r.aktiv;
    r.aktiv = true;
    Regelwerk w;
    try
    {
      w = Automatik.pruefen(List.of(r));
    }
    finally
    {
      r.aktiv = an;
    }
    Hilfe.meldung("Noch nicht aufgeteilte Umsätze ab " + r.ab.format(Hilfe.DATUM) + ": " + w.aufteilen.size() + " passen, bei " + w.pruefen.size()
        + " weicht der Betrag ab");
  }

  private void speichern() throws Exception
  {
    pruefen();
    if (r.bezeichnung == null)
      throw new ApplicationException("Bitte eine Bezeichnung eingeben.");
    Datenbank.speichern(r);
    Regelwerk w = Automatik.anwenden();
    Hilfe.meldung("Regel gespeichert. " + Automatik.text(w));
    GUI.startView(Regeln.class, null);
  }
}
