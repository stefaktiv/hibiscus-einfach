/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.TabFolder;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich.Status;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.Action;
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
import de.willuhn.jameica.hbci.gui.action.UmsatzDetail;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.util.ApplicationException;

/** Eine regelmaessige Zahlung mit ihren Buchungen und Einstellungen. */
public class PostenDetail extends AbstractView
{
  private static final Integer[] MONATE = { 1, 2, 3, 6, 12 };

  private Posten p;

  @Override
  public void bind() throws Exception
  {
    p = (Posten) getCurrentObject();
    if (p == null)
    {
      p = new Posten();
      p.faellig = LocalDate.now();
      p.betrag = Double.NaN;
    }
    GUI.getView().setTitle(p.id == 0 ? "Neue regelmäßige Zahlung" : p.bezeichnung);
    TabFolder f = new TabFolder(getParent(), SWT.NONE);
    f.setLayoutData(new GridData(GridData.FILL_BOTH));
    if (p.id != 0)
      zahlungen(new TabGroup(f, "Zahlungen", true));
    bearbeiten(new TabGroup(f, "Bearbeiten", true), new TabGroup(f, "Erkennung", true));
  }

  // ---------------------------------------------------------------- Zahlungen

  /** Eine Faelligkeit oder eine zusaetzliche Zahlung. */
  public static class Zeile
  {
    private final LocalDate faellig;
    final Buchung b;
    private final Double vorher;
    private final int toleranz;

    Zeile(LocalDate faellig, Buchung b, Double vorher, int toleranz)
    {
      this.faellig = faellig;
      this.b = b;
      this.vorher = vorher;
      this.toleranz = toleranz;
    }

    LocalDate tag()
    {
      return b == null ? faellig : b.datum;
    }

    public Date getFaellig()
    {
      return Hilfe.date(faellig);
    }

    public Date getGebucht()
    {
      return b == null ? null : Hilfe.date(b.datum);
    }

    public Double getBetrag()
    {
      return b == null ? null : (Double) b.betrag;
    }

    public String getAenderung()
    {
      if (b == null || vorher == null || Math.abs(b.betrag - vorher) < 0.005)
        return "";
      double d = Math.abs(b.betrag) - Math.abs(vorher);
      return (d > 0 ? "+" : "-") + Hilfe.euro(Math.abs(d));
    }

    public String getName()
    {
      return b == null ? "" : b.name;
    }

    public String getHinweis()
    {
      if (b == null)
        return "fehlt";
      if (faellig == null)
        return "zusätzliche Zahlung";
      long t = b.datum.toEpochDay() - faellig.toEpochDay();
      return Math.abs(t) <= toleranz ? "" : Math.abs(t) + " Tage " + (t > 0 ? "später" : "früher");
    }
  }

  private void zahlungen(TabGroup t) throws Exception
  {
    Abgleich.Ergebnis e = new Zahlungen().abgleich.ergebnis(p);
    if (e == null)
      throw new ApplicationException("Diese Zahlung gibt es nicht mehr.");
    String status = PostenListe.text(e);
    t.addText(Zahlungen.rhythmus(p.monate) + " " + Hilfe.euro(p.betrag) + (status.isEmpty() ? "" : ", " + status)
        + (e.naechste == null || e.fehltSeit != null ? "" : ". Nächster Termin: " + e.naechste.format(Hilfe.DATUM)), true);

    if (e.status == Status.BETRAG)
    {
      ButtonArea b = new ButtonArea();
      b.addButton("Künftig mit " + Hilfe.euro(e.letzte.betrag) + " rechnen", x -> Hilfe.ausfuehren(() -> {
        PostenListe.betragUebernehmen(e);
        GUI.startView(PostenDetail.class, e.posten);
      }), null, false, "emblem-default.png");
      t.addButtonArea(b);
    }

    List<Zeile> zeilen = new ArrayList<>();
    Double vorher = null;
    for (Abgleich.Termin x : e.termine)
    {
      zeilen.add(new Zeile(x.faellig, x.buchung, vorher, p.toleranzTage));
      if (x.buchung != null)
        vorher = x.buchung.betrag;
    }
    for (Buchung b : e.weitere)
      zeilen.add(new Zeile(null, b, null, 0));
    zeilen.sort(Comparator.comparing(Zeile::tag));
    Collections.reverse(zeilen);

    TablePart l = new TablePart(zeilen, x -> Hilfe.ausfuehren(() -> oeffnen((Zeile) x)));
    l.addColumn("Fällig", "faellig", new DateFormatter());
    l.addColumn("Gebucht", "gebucht", new DateFormatter());
    l.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    l.addColumn("Änderung", "aenderung", null, false, Column.ALIGN_RIGHT);
    l.addColumn("Hinweis", "hinweis");
    l.addColumn("Zahlungspartner", "name");
    l.setMulti(false);
    Hilfe.festeReihenfolge(l);
    l.setFormatter(i -> {
      if (i != null && i.getData() instanceof Zeile)
        Hilfe.faerben(i, ((Zeile) i.getData()).b == null, false);
    });
    ContextMenu m = new ContextMenu();
    m.addItem(new Eintrag("Umsatz öffnen", x -> Hilfe.ausfuehren(() -> oeffnen((Zeile) x)), "document-open.png"));
    m.addItem(new Eintrag("Gehört nicht dazu", x -> Hilfe.ausfuehren(() -> {
      Datenbank.zuordnen(List.of(((Zeile) x).b.id), Abgleich.KEINE);
      Hilfe.meldung("Zuordnung entfernt");
      GUI.startView(PostenDetail.class, p);
    }), "list-remove.png"));
    l.setContextMenu(m);
    l.paint(Hilfe.bereich(t, 0));
  }

  /** Nur fuer Zeilen mit Umsatz. */
  private static class Eintrag extends CheckedSingleContextMenuItem
  {
    Eintrag(String text, Action a, String bild)
    {
      super(text, a, bild);
    }

    @Override
    public boolean isEnabledFor(Object o)
    {
      return super.isEnabledFor(o) && o instanceof Zeile && ((Zeile) o).b != null;
    }
  }

  private static void oeffnen(Zeile z) throws Exception
  {
    Umsatz u = Zahlungen.umsatz(z.b);
    if (u != null)
      new UmsatzDetail().handleAction(u);
  }

  // ---------------------------------------------------------------- Bearbeiten

  private void bearbeiten(TabGroup t, TabGroup t2) throws Exception
  {
    TextInput name = text("Bezeichnung", p.bezeichnung, 100);
    name.setMandatory(true);
    SelectInput art = new SelectInput(Arrays.asList("Ausgabe", "Einnahme"), p.betrag > 0 ? "Einnahme" : "Ausgabe");
    art.setName("Art");
    DecimalInput betrag = new DecimalInput(Math.abs(p.betrag), Hilfe.format("0.00"));
    betrag.setName("Betrag");
    betrag.setComment("Euro");
    List<String> namen = new ArrayList<>();
    for (int m : MONATE)
      namen.add(Zahlungen.rhythmus(m));
    SelectInput rhythmus = new SelectInput(namen, Zahlungen.rhythmus(p.monate));
    rhythmus.setName("Rhythmus");
    DateInput faellig = new DateInput(Hilfe.date(p.faellig));
    faellig.setName("Fällig am");
    faellig.setComment("ein vergangener oder künftiger Termin genügt");
    DateInput ende = new DateInput(Hilfe.date(p.ende));
    ende.setName("Endet am");
    ende.setComment("leer = läuft weiter");
    DecimalInput prozent = new DecimalInput(p.toleranzProzent, Hilfe.format("0.##"));
    prozent.setName("Erlaubte Abweichung beim Betrag");
    prozent.setComment("Prozent, darüber erscheint „Betrag geändert“");
    DecimalInput tage = new DecimalInput((double) p.toleranzTage, Hilfe.format("0"));
    tage.setName("Erlaubte Abweichung beim Termin");
    tage.setComment("Tage, danach erscheint „überfällig“");
    CheckboxInput streng = new CheckboxInput(p.streng);
    streng.setName("Nur zuordnen, wenn der Betrag passt");
    TextInput partner = text("Name", p.name, 255);
    TextInput iban = text("IBAN", p.iban, 50);
    TextInput glaeubiger = text("Gläubiger-ID", p.glaeubiger, 50);
    TextInput mandat = text("Mandatsreferenz", p.mandat, 100);
    TextInput suchtext = text("Muss enthalten", p.suchtext, 255);
    suchtext.setComment("Name oder Verwendungszweck, darf leer sein");
    TextInput notiz = text("Notiz", p.notiz, 1000);

    t.addInput(name);
    t.addInput(art);
    t.addInput(betrag);
    t.addInput(rhythmus);
    t.addInput(faellig);
    t.addInput(ende);
    t.addInput(notiz);
    t2.addText("Es genügt, wenn Gläubiger-ID, IBAN oder Name passt. Der Name darf abweichend geschrieben sein. "
        + "Ist alles leer, zählt die Bezeichnung als Name.", true);
    t2.addInput(partner);
    t2.addInput(iban);
    t2.addInput(glaeubiger);
    t2.addInput(mandat);
    t2.addInput(suchtext);
    t2.addInput(prozent);
    t2.addInput(tage);
    t2.addInput(streng);

    Action speichern = x -> Hilfe.ausfuehren(() -> {
      Posten n = new Posten();
      n.id = p.id;
      n.bezeichnung = Hilfe.text(name);
      n.betrag = Math.abs(Hilfe.zahl(betrag)) * ("Einnahme".equals(art.getValue()) ? 1 : -1);
      n.monate = MONATE[namen.indexOf(rhythmus.getValue())];
      n.faellig = Hilfe.datum(faellig);
      n.ende = ende.getValue() == null ? null : Hilfe.datum(ende);
      n.toleranzProzent = Hilfe.zahl(prozent);
      n.toleranzTage = (int) Hilfe.zahl(tage);
      n.streng = Boolean.TRUE.equals(streng.getValue());
      n.name = Hilfe.text(partner);
      n.iban = Hilfe.text(iban);
      n.glaeubiger = Hilfe.text(glaeubiger);
      n.mandat = Hilfe.text(mandat);
      n.suchtext = Hilfe.text(suchtext);
      n.notiz = Hilfe.text(notiz);
      if (n.bezeichnung == null)
        throw new ApplicationException("Bitte eine Bezeichnung eingeben.");
      if (n.betrag == 0)
        throw new ApplicationException("Bitte einen Betrag eingeben.");
      if (n.name == null && n.iban == null && n.glaeubiger == null && n.suchtext == null)
        n.name = n.bezeichnung;
      if (n.toleranzProzent < 0 || n.toleranzProzent > 1000 || n.toleranzTage < 0 || n.toleranzTage > 100)
        throw new ApplicationException("Die erlaubte Abweichung ist ungültig.");
      Datenbank.speichernPosten(List.of(n));
      Hilfe.meldung("Regelmäßige Zahlung gespeichert");
      GUI.startView(PostenDetail.class, n);
    });
    // Ein Knopf je Reiter, beide speichern alles
    for (TabGroup g : new TabGroup[] { t, t2 })
    {
      ButtonArea b = new ButtonArea();
      if (p.id != 0)
        b.addButton("Löschen...", x -> Hilfe.ausfuehren(() -> PostenListe.loeschen(p)), null, false, "user-trash-full.png");
      b.addButton("Speichern", speichern, null, g == t, "document-save.png");
      g.addButtonArea(b);
    }
  }

  private static TextInput text(String name, String wert, int laenge)
  {
    TextInput i = new TextInput(wert, laenge);
    i.setName(name);
    return i;
  }
}
