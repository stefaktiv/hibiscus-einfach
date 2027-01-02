/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.io.File;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.rechnung.Zeichen;
import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Splitkategorie;
import de.stefaktiv.hibiscus.haushalt.daten.WisoUebernahme;
import de.stefaktiv.hibiscus.haushalt.karte.Kartenzugang;
import de.stefaktiv.hibiscus.haushalt.paypal.Zugang;
import de.stefaktiv.hibiscus.haushalt.rechnung.Csv;
import de.stefaktiv.hibiscus.haushalt.rechnung.Pfade;
import de.stefaktiv.hibiscus.haushalt.rechnung.Qif;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoAbgleich;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoAbgleich.Status;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoListe;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.FileInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Color;
import de.willuhn.jameica.gui.util.LabelGroup;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.gui.input.KontoInput;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.system.BackgroundTask;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/** Uebernimmt die Umsaetze eines Kontos aus dem Export von WISO Mein Geld. */
public class WisoUmsaetze extends AbstractView
{
  /** So viele Tage liefern Banken ueblicherweise beim Abruf. */
  private static final int BANKTAGE = 90;
  private static final int ZEILEN = 500;
  private static final String NUR_HIBISCUS = "nur in Hibiscus, nicht in WISO";

  /** Eingaben und Ergebnis der Pruefung. */
  static class Stand
  {
    Konto konto;
    String datei;
    String baum;
    /** Konten in der Datei. */
    List<String> wisoKonten = List.of();
    String wisoKonto;
    /** Kontostand vor der ersten Buchung laut WISO in Cent oder null. */
    Long wisoAnfang;
    boolean standPasstNicht;
    List<WisoListe.Sprung> spruenge = List.of();
    /** Eingabe des Benutzers oder null. */
    LocalDate wunsch;
    LocalDate bis;
    WisoAbgleich abgleich;
    int kategorien;
    Status zeigen;
    /** Statt der Liste die Tage um diese Stelle zeigen: ein Bruch, ein Sprung oder null. */
    Object stelle;
    /** Meldung, wenn die Pruefung nicht geklappt hat. */
    String fehler;

    void pruefen() throws Exception
    {
      File f = new File(datei);
      if (!f.isFile())
        throw new ApplicationException("Die Datei gibt es nicht: " + datei);
      List<Qif.Satz> saetze = saetze(Files.readAllBytes(f.toPath()));
      abgleich = null;
      if (saetze == null)
        return;
      List<Buchung> umsaetze = Datenbank.umsaetze(Integer.parseInt(konto.getID()));
      bis = wunsch != null ? wunsch : grenze(saetze);
      if (paypal())
        for (Qif.Satz q : saetze)
          q.code = WisoAbgleich.code(q.zweck);
      // Ohne Abruf ist der Stand noch nicht bekannt
      Long stand = gerechnet() && konto.getSaldoDatum() != null && !umsaetze.isEmpty() ? Math.round(konto.getSaldo() * 100) : null;
      abgleich = new WisoAbgleich(saetze, umsaetze, bis, wisoAnfang, stand);
      kategorien = WisoUebernahme.neueKategorien(abgleich);
    }

    /** @return null, wenn der Benutzer erst das Konto auswaehlen muss. */
    private List<Qif.Satz> saetze(byte[] b) throws Exception
    {
      if (Csv.text(b).stripLeading().startsWith("!"))
        return Qif.lesen(Zeichen.ohneEmoji(Csv.text(b)));
      List<List<String>> bekannt = WisoUebernahme.vorhandene();
      if (baum != null)
        bekannt = Pfade.baum(Csv.text(Files.readAllBytes(new File(baum).toPath())));
      Map<String, WisoListe.Konto> l = WisoListe.lesen(b, new Pfade(bekannt));
      wisoKonten = new ArrayList<>(l.keySet());
      if (wisoKonten.size() == 1)
        wisoKonto = wisoKonten.get(0);
      WisoListe.Konto k = l.get(wisoKonto);
      if (k == null)
        return null;
      wisoAnfang = k.anfang;
      standPasstNicht = k.standPasstNicht;
      spruenge = k.spruenge;
      return k.saetze;
    }

    /** Was die Bank noch liefern kann, soll auch von dort kommen. Sonst wird es beim Abruf doppelt. */
    private LocalDate grenze(List<Qif.Satz> saetze) throws Exception
    {
      // Zahlungen ueber PayPal und Amazon Visa erkennt der naechste Abruf wieder
      if (offline() || gerechnet())
        return saetze.get(saetze.size() - 1).datum;
      Date d = konto.getSaldoDatum();
      LocalDate abruf = d == null ? LocalDate.now() : new Date(d.getTime()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
      return abruf.minusDays(BANKTAGE);
    }

    boolean paypal()
    {
      return Zugang.zustaendig(konto);
    }

    /** Nur der heutige Stand kommt vom Anbieter, die Staende der einzelnen Umsaetze rechnet das Plugin. */
    boolean gerechnet()
    {
      return paypal() || Kartenzugang.zustaendig(konto);
    }

    boolean offline() throws Exception
    {
      return konto.hasFlag(Konto.FLAG_OFFLINE) || konto.hasFlag(Konto.FLAG_DISABLED);
    }
  }

  /** Eine Zeile der Vorschau. */
  public static class Zeile
  {
    private final Qif.Satz satz;
    private final String status;

    Zeile(WisoAbgleich.Eintrag e)
    {
      satz = e.satz;
      status = e.status.toString();
    }

    /** Umsatz, der nur in Hibiscus steht. */
    Zeile(Qif.Satz satz)
    {
      this.satz = satz;
      status = NUR_HIBISCUS;
    }

    public Date getDatum()
    {
      return Hilfe.date(satz.datum);
    }

    public String getName()
    {
      return satz.name;
    }

    public String getZweck()
    {
      return satz.zweck;
    }

    public String getKategorie()
    {
      return satz.teile.isEmpty() ? String.join(" > ", satz.kategorie) : "aufgeteilt in " + satz.teile.size() + " Teile";
    }

    public Double getBetrag()
    {
      return satz.cent / 100.0;
    }

    public String getStatus()
    {
      return status;
    }
  }

  private KontoInput konto;
  private FileInput datei;
  private FileInput baum;
  private SelectInput wisoKonto;
  private DateInput bis;

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Umsätze aus WISO Mein Geld übernehmen");
    Stand s = getCurrentObject() instanceof Stand ? (Stand) getCurrentObject() : new Stand();

    LabelGroup g = new LabelGroup(getParent(), "Datei auswählen");
    // Nach der Pruefung braucht das Ergebnis den Platz
    if (s.abgleich == null)
      g.addText("In WISO unter „Ansicht > Buchungsliste anpassen“ alle Spalten einblenden, dann „Buchungen > Aktionen > Export > "
          + "Excel/CSV-Datei“ wählen und Splitbuchungen mit exportieren. Vorher die Umsätze in Hibiscus abrufen und die Datenbank sichern. In Hibiscus muss nichts gelöscht werden: "
          + "Eingefügt wird nur, was fehlt.", true);
    konto = new KontoInput(s.konto, KontoFilter.ALL);
    konto.setSupportGroups(false);
    datei = new FileInput(s.datei, false, new String[] { "*.xlsx;*.csv;*.qif", "*.*" });
    baum = new FileInput(s.baum, false, new String[] { "*.Tre;*.tre", "*.*" });
    bis = new DateInput(Hilfe.date(s.wunsch));
    bis.setComment("leer = automatisch");
    g.addLabelPair("Konto in Hibiscus", konto);
    g.addLabelPair("Datei aus WISO", datei);
    g.addLabelPair("Kategorienbaum (.Tre)", baum);
    wisoKonto = null;
    if (s.wisoKonten.size() > 1)
    {
      wisoKonto = new SelectInput(s.wisoKonten, s.wisoKonto);
      wisoKonto.setPleaseChoose("Bitte auswählen");
      g.addLabelPair("Konto in WISO", wisoKonto);
    }
    g.addLabelPair("Fehlende einfügen bis", bis);

    if (s.fehler != null)
      new LabelGroup(getParent(), "Prüfung nicht möglich").addText(s.fehler, true, Color.ERROR);
    else if (s.abgleich != null)
      ergebnis(s);
    else if (s.wisoKonten.size() > 1)
      new LabelGroup(getParent(), "Konto auswählen").addText("Die Datei enthält " + s.wisoKonten.size()
          + " Konten. Bitte oben bei „Konto in WISO“ das passende auswählen und noch einmal prüfen.", true);

    ButtonArea b = new ButtonArea();
    b.addButton("Prüfen", x -> Hilfe.ausfuehren(this::pruefen), null, s.abgleich == null, "view-refresh.png");
    if (s.abgleich != null && s.abgleich.anzahl(Status.NEU) + s.abgleich.anzahl(Status.KATEGORIE) + s.abgleich.anzahl(Status.AUFTEILEN) > 0)
      b.addButton("Übernehmen", x -> Hilfe.ausfuehren(() -> uebernehmen(s)), null, true, "document-save.png");
    b.paint(getParent());
  }

  private void pruefen() throws Exception
  {
    Stand s = new Stand();
    s.konto = (Konto) konto.getValue();
    s.datei = Hilfe.text(datei);
    if (s.konto == null)
      throw new ApplicationException("Bitte das Konto auswählen, zu dem die Datei gehört.");
    if (s.datei == null)
      throw new ApplicationException("Bitte die Datei aus WISO auswählen.");
    s.baum = Hilfe.text(baum);
    if (s.baum != null && !new File(s.baum).isFile())
      throw new ApplicationException("Die Datei gibt es nicht: " + s.baum);
    s.wisoKonto = wisoKonto == null ? null : (String) wisoKonto.getValue();
    s.wunsch = bis.getValue() == null ? null : Hilfe.datum(bis);
    try
    {
      s.pruefen();
    }
    catch (ApplicationException e)
    {
      // In der Statuszeile waere der Text zu lang
      s.abgleich = null;
      s.fehler = e.getMessage();
    }
    GUI.startView(WisoUmsaetze.class, s);
  }

  private void ergebnis(Stand s) throws Exception
  {
    WisoAbgleich a = s.abgleich;
    List<WisoAbgleich.Eintrag> l = a.eintraege;
    LabelGroup g = new LabelGroup(getParent(), "Ergebnis der Prüfung");
    g.addText(l.size() + " Buchungen vom " + l.get(0).satz.datum.format(Hilfe.DATUM) + " bis "
        + l.get(l.size() - 1).satz.datum.format(Hilfe.DATUM) + ". " + zahlen(a) + ", neue Kategorien: " + s.kategorien + ".", true);
    kontostand(g, s);
    if (a.anzahl(Status.SPAETER) > 0)
      g.addText("Nach dem " + s.bis.format(Hilfe.DATUM) + " fehlen Buchungen in Hibiscus: " + a.anzahl(Status.SPAETER) + ". Sie bleiben weg, "
          + "weil die Bank sie noch liefern kann und sie dann doppelt wären. Rufe zuerst die Umsätze ab und prüfe noch einmal.", true, Color.ERROR);
    if (a.anzahl(Status.UNSICHER) > 0)
      g.addText("Bei „vermutlich vorhanden“ stimmen Betrag und ungefähr der Tag, aber nicht der Name. Diese Buchungen werden nicht eingefügt.",
          true);
    if (a.anzahl(Status.ZUVIEL) > 0)
      g.addText("Nur in WISO stehen Buchungen, die es nach dem Kontostand der Bank dort nicht gab: " + a.anzahl(Status.ZUVIEL)
          + ". Sie werden nicht eingefügt. Unter „Anzeigen“ kannst du sie ansehen.", true, Color.ERROR);
    List<Buchung> nur = a.endstand == null ? List.of() : a.nurHibiscus();
    if (a.endstand != null)
      paypal(g, a, nur);
    List<Qif.Satz> weit = a.weitAuseinander();
    if (!weit.isEmpty())
    {
      List<String> x = new ArrayList<>();
      for (Qif.Satz q : weit.subList(Math.max(0, weit.size() - 5), weit.size()))
        x.add((q.zeile > 0 ? "Zeile " + q.zeile + ": " : "") + "Buchung " + q.datum.format(Hilfe.DATUM) + ", Wertstellung " + q.valuta.format(Hilfe.DATUM) + ", "
            + Hilfe.euro(q.cent / 100.0));
      g.addText("Bei " + weit.size() + (weit.size() == 1 ? " Buchung" : " Buchungen") + " liegen Buchungsdatum und Wertstellung mehr als einen Monat "
          + "auseinander. Bitte in WISO nachsehen, ob das stimmt. " + (weit.size() > 5 ? "Die letzten fünf: " : "") + String.join("; ", x) + ".", true,
          Color.ERROR);
    }
    for (int i = 0; i < Math.min(3, a.brueche.size()); ++i)
      g.addText(bruch(a.brueche.get(i)), true, geklaert(a.brueche.get(i)) ? null : Color.ERROR);
    if (a.brueche.size() > 3)
      g.addText("Der Kontostand der Bank passt an " + (a.brueche.size() - 3) + " weiteren Stellen nicht.", true, Color.ERROR);

    if (s.zeigen == null)
    {
      // Zuerst die Stelle, die noch zu klaeren ist
      if (!a.brueche.isEmpty())
        s.stelle = a.brueche.get(a.brueche.size() - 1);
      if (!s.spruenge.isEmpty() && (s.stelle == null || geklaert((WisoAbgleich.Bruch) s.stelle)))
        s.stelle = s.spruenge.get(s.spruenge.size() - 1);
    }
    if (s.zeigen == null)
      for (Status x : new Status[] { Status.ZUVIEL, Status.SPAETER, Status.UNSICHER, Status.NEU, Status.KATEGORIE, Status.AUFTEILEN, Status.DA })
        if (s.zeigen == null && a.anzahl(x) > 0)
          s.zeigen = x;
    List<Object> wahl = new ArrayList<>();
    for (int i = a.brueche.size() - 1; i >= 0 && wahl.size() < 20; --i)
      wahl.add(a.brueche.get(i));
    for (int i = s.spruenge.size() - 1; i >= 0 && wahl.size() < 40; --i)
      wahl.add(s.spruenge.get(i));
    for (Status x : Status.values())
      if (a.anzahl(x) > 0)
        wahl.add(x);
    if (!nur.isEmpty())
      wahl.add(NUR_HIBISCUS);
    SelectInput zeigen = new SelectInput(wahl, s.stelle != null ? s.stelle : s.zeigen);
    zeigen.addListener(e -> {
      Object x = zeigen.getValue();
      if (x != null && x != (s.stelle != null ? s.stelle : s.zeigen))
      {
        s.stelle = x instanceof Status ? null : x;
        if (s.stelle == null)
          s.zeigen = (Status) x;
        GUI.startView(WisoUmsaetze.class, s);
      }
    });
    if (s.stelle == null && a.anzahl(s.zeigen) > ZEILEN)
      zeigen.setComment("Die Liste zeigt die neuesten " + ZEILEN + ".");
    g.addLabelPair("Anzeigen", zeigen);

    if (s.stelle instanceof WisoListe.Sprung)
    {
      g.addText("Rot: Der Stand ändert sich um einen anderen Betrag, als gebucht ist. Dort fehlt eine Buchung oder der Betrag ist anders.", true,
          Color.COMMENT);
      luecke((WisoListe.Sprung) s.stelle);
      return;
    }
    if (s.stelle == NUR_HIBISCUS)
    {
      tabelle(nur);
      return;
    }
    if (s.stelle != null)
    {
      g.addText("Rot: Der Betrag entspricht genau der Abweichung. „Gerechnet“ ist der Stand am Tagesende nach den Umsätzen.", true, Color.COMMENT);
      stelle(a.umgebung((WisoAbgleich.Bruch) s.stelle));
      return;
    }
    List<Zeile> zeilen = new ArrayList<>();
    for (int i = l.size() - 1; i >= 0 && zeilen.size() < ZEILEN; --i)
      if (l.get(i).status == s.zeigen)
        zeilen.add(new Zeile(l.get(i)));
    liste(zeilen);
  }

  private static void paypal(LabelGroup g, WisoAbgleich a, List<Buchung> nur)
  {
    long summe = 0;
    int n = 0;
    for (WisoAbgleich.Eintrag e : a.eintraege)
      if (e.status == Status.NEU && WisoAbgleich.ausgleich(e.satz))
      {
        summe += e.satz.cent;
        n++;
      }
    if (n > 0)
      g.addText("Darunter sind " + n + (n == 1 ? " automatische Ausgleichsbuchung" : " automatische Ausgleichsbuchungen") + " von WISO über zusammen "
          + Hilfe.euro(summe / 100.0) + ". Damit hat WISO den Stand an PayPal angepasst, wenn eine Bewegung fehlte. Sie werden mit eingefügt, "
          + "sonst stimmt der Kontostand früherer Tage nicht.", true);
    if (!nur.isEmpty())
      g.addText((nur.size() == 1 ? "Nur in Hibiscus steht in diesem Zeitraum 1 Umsatz über " : "Nur in Hibiscus stehen in diesem Zeitraum " + nur.size() + " Umsätze über zusammen ")
          + Hilfe.euro(nur.stream().mapToDouble(b -> b.betrag).sum()) + ". Die Liste dazu gibt es unter „Anzeigen“.", true);
  }

  private void tabelle(List<Buchung> l) throws Exception
  {
    List<Zeile> zeilen = new ArrayList<>();
    for (int i = l.size() - 1; i >= 0 && zeilen.size() < ZEILEN; --i)
    {
      Qif.Satz q = new Qif.Satz();
      q.datum = l.get(i).datum;
      q.name = l.get(i).name;
      q.zweck = l.get(i).zweck;
      q.cent = Math.round(l.get(i).betrag * 100);
      zeilen.add(new Zeile(q));
    }
    liste(zeilen);
  }

  private void liste(List<Zeile> zeilen) throws Exception
  {
    TablePart t = new TablePart(zeilen, null);
    t.addColumn("Datum", "datum", new DateFormatter());
    t.addColumn("Name", "name");
    t.addColumn("Verwendungszweck", "zweck");
    t.addColumn("Kategorie", "kategorie");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Status", "status");
    t.paint(getParent());
  }

  /** Wo die Buchung in der Datei steht. */
  private static String ort(WisoAbgleich.Eintrag e)
  {
    String text = (e.satz.name + " " + e.satz.zweck).trim().replaceAll("\\s+", " ");
    return (e.satz.zeile > 0 ? "Zeile " + e.satz.zeile + ", " : "") + e.satz.datum.format(Hilfe.DATUM) + " "
        + (text.length() > 60 ? text.substring(0, 60) + "…" : text);
  }

  private static boolean geklaert(WisoAbgleich.Bruch b)
  {
    return b.vorgezogen != null || !b.nachgeholt.isEmpty();
  }

  /** Tabelle mit den Buchungen um eine Stelle, an der in der Datei aus WISO etwas fehlt. */
  private void luecke(WisoListe.Sprung x) throws Exception
  {
    List<Schritt> zeilen = new ArrayList<>();
    Long vorher = null;
    for (Qif.Satz z : x.umgebung)
    {
      zeilen.add(new Schritt(z, vorher));
      if (z.stand != null)
        vorher = z.stand;
      else if (vorher != null)
        vorher += z.cent;
    }
    TablePart t = new TablePart(zeilen, null);
    t.addColumn("Wertstellung", "valuta", new DateFormatter());
    t.addColumn("Gebucht", "datum", new DateFormatter());
    t.addColumn("Name und Zweck", "text");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Stand WISO", "stand", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Nicht erklärt", "rest", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.setFormatter(i -> i.setForeground(((Schritt) i.getData()).getRest() != null ? Color.ERROR.getSWTColor() : null));
    t.paint(getParent());
  }

  /** Zeile dieser Tabelle. */
  public static class Schritt
  {
    private final Qif.Satz z;
    private final Long vorher;

    Schritt(Qif.Satz z, Long vorher)
    {
      this.z = z;
      this.vorher = vorher;
    }

    public Date getValuta()
    {
      return Hilfe.date(z.valuta);
    }

    public Date getDatum()
    {
      return Hilfe.date(z.datum);
    }

    public String getText()
    {
      return (z.name + " " + z.zweck).trim();
    }

    public Double getBetrag()
    {
      return z.cent / 100.0;
    }

    public Double getStand()
    {
      return z.stand == null ? null : z.stand / 100.0;
    }

    /** Aenderung des Stands, die nicht zum Betrag passt, oder null. */
    public Double getRest()
    {
      return z.stand == null || vorher == null || z.stand - vorher == z.cent ? null : (z.stand - vorher - z.cent) / 100.0;
    }
  }

  /** Tabelle mit den Tagen um eine Stelle, an der der Kontostand nicht passt. */
  private void stelle(List<WisoAbgleich.Zeile> l) throws Exception
  {
    List<Tag> zeilen = new ArrayList<>();
    for (WisoAbgleich.Zeile z : l)
      zeilen.add(new Tag(z));
    TablePart t = new TablePart(zeilen, null);
    t.addColumn("Datum", "datum", new DateFormatter());
    t.addColumn("Name und Zweck", "text");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Steht in", "ort");
    t.addColumn("Stand Bank", "bank", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Gerechnet", "gerechnet", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Stand WISO", "wiso", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("WISO minus Bank", "unterschied", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Buchung in WISO", "buchung");
    t.setFormatter(i -> i.setForeground(((Tag) i.getData()).z.treffer ? Color.ERROR.getSWTColor() : null));
    t.paint(getParent());
  }

  /** Zeile dieser Tabelle. */
  public static class Tag
  {
    private final WisoAbgleich.Zeile z;

    Tag(WisoAbgleich.Zeile z)
    {
      this.z = z;
    }

    public Date getDatum()
    {
      return Hilfe.date(z.datum);
    }

    public String getText()
    {
      String name = z.bank != null ? z.bank.name : z.wiso.satz.name;
      String zweck = z.bank != null ? z.bank.zweck : z.wiso.satz.zweck;
      return ((name == null ? "" : name) + " " + (zweck == null ? "" : zweck)).trim();
    }

    public Double getBetrag()
    {
      return z.cent / 100.0;
    }

    public String getOrt()
    {
      if (z.wiso == null)
        return "nur Hibiscus";
      if (z.bank == null)
        return z.wiso.status == Status.NEU ? "nur WISO, wird eingefügt" : "nur WISO, wird nicht eingefügt";
      return z.wiso.satz.datum.equals(z.datum) ? "beiden" : "beiden, in WISO am " + z.wiso.satz.datum.format(Hilfe.DATUM);
    }

    /** Unterschied am Ende des Tages. */
    public Double getUnterschied()
    {
      return z.wisoMinusBank == null ? null : z.wisoMinusBank / 100.0;
    }

    public String getBuchung()
    {
      return z.wiso == null ? "" : ort(z.wiso);
    }

    public Double getBank()
    {
      return z.standBank == null ? null : z.standBank / 100.0;
    }

    public Double getGerechnet()
    {
      return z.gerechnet == null ? null : z.gerechnet / 100.0;
    }

    public Double getWiso()
    {
      return z.standWiso == null ? null : z.standWiso / 100.0;
    }
  }

  private static String bruch(WisoAbgleich.Bruch b)
  {
    if (!b.nachgeholt.isEmpty())
    {
      if (!b.doppelt.isEmpty())
      {
        List<String> l = new ArrayList<>();
        b.nachgeholt.forEach(e -> l.add(ort(e)));
        b.doppelt.forEach(e -> l.add(ort(e)));
        return "In der Datei aus WISO steht der Betrag " + Hilfe.euro(b.doppelt.get(0).satz.cent / 100.0) + " mehrmals: " + String.join("; ", l)
            + ". Die Bank hat davon weniger geliefert. Bitte vergleiche das mit WISO. Der Kontostand geht nur mit allen auf, deshalb werden sie eingefügt.";
      }
      StringBuilder sb = new StringBuilder("Bis zum " + b.davor.format(Hilfe.DATUM) + " weicht der Stand in WISO um " + Hilfe.euro(Math.abs(b.differenz))
          + " von der Bank ab, danach stimmen beide überein. Den Unterschied gleicht aus, was nur in WISO steht: ");
      String komma = "";
      for (WisoAbgleich.Eintrag e : b.nachgeholt)
      {
        sb.append(komma).append(e.satz.datum.format(Hilfe.DATUM)).append(" über ").append(Hilfe.euro(e.satz.cent / 100.0));
        komma = ", ";
      }
      return sb.append(". Es wird deshalb eingefügt.").toString();
    }
    if (b.vorgezogen != null)
      return "Der Kontostand der Bank vom " + b.davor.format(Hilfe.DATUM) + " weicht um " + Hilfe.euro(Math.abs(b.differenz)) + " ab. Der Umsatz vom " + b.vorgezogen.datum.format(Hilfe.DATUM) + " über " + Hilfe.euro(b.vorgezogen.betrag)
          + " hat genau diesen Betrag. Wahrscheinlich hat die Bank ihn dort schon eingerechnet und es fehlt nichts. "
          + "Die älteren Kontostände rechnet das Plugin deshalb nur aus den Umsätzen.";
    StringBuilder sb = new StringBuilder("Zwischen dem " + b.davor.format(Hilfe.DATUM) + " und dem " + b.datum.format(Hilfe.DATUM)
        + " passt der Kontostand der Bank nicht zu den Umsätzen. Es " + (b.differenz > 0 ? "fehlt eine Gutschrift oder eine Abbuchung ist zu viel"
            : "fehlt eine Abbuchung oder eine Gutschrift ist zu viel") + ", zusammen " + Hilfe.euro(Math.abs(b.differenz)) + ".");
    if (b.neu.isEmpty())
      return sb.append(" Aus WISO wird dort nichts eingefügt.").toString();
    sb.append(" Aus WISO werden dort eingefügt: ");
    for (int i = 0; i < Math.min(4, b.neu.size()); ++i)
      sb.append(i > 0 ? "; " : "").append(b.neu.get(i).satz.datum.format(Hilfe.DATUM)).append(" ").append(b.neu.get(i).satz.name).append(" ")
          .append(Hilfe.euro(b.neu.get(i).satz.cent / 100.0));
    return sb.append(b.neu.size() > 4 ? " und weitere." : ".").toString();
  }

  private static void kontostand(LabelGroup g, Stand s)
  {
    WisoAbgleich a = s.abgleich;
    String bank = a.endstand == null ? "Bank" : s.paypal() ? "PayPal" : "Zinia";
    String text = "Kontostand vor der ersten Buchung: " + Hilfe.euro(a.anfang) + ". ";
    boolean fehler = false;
    if (!a.geprueft)
      text += s.wisoAnfang != null ? "Er stammt aus WISO, weil es in diesem Konto keinen Kontostand der Bank gibt."
          : "In diesem Konto gibt es keinen Kontostand der Bank. Das Plugin rechnet deshalb ab 0 Euro.";
    else if (s.wisoAnfang != null)
    {
      double d = a.anfang - s.wisoAnfang / 100.0;
      fehler = Math.abs(d) >= 0.005;
      text += fehler ? "Laut WISO waren es " + Hilfe.euro(s.wisoAnfang / 100.0) + ". Es fehlt etwas oder ist doppelt, zusammen " + Hilfe.euro(d) + "."
          : a.standAusWiso ? "Bank und WISO stimmen überein. Die Kontostände vor der Lücke kommen aus WISO." : bank + " und WISO stimmen überein.";
    }
    else
      text += "Gerechnet vom heutigen Kontostand rückwärts. Er muss mit WISO übereinstimmen, sonst fehlt etwas oder ist doppelt.";
    if (s.standPasstNicht)
      text += " Die Spalte „Stand“ in der Datei passt nicht zur Summe der Buchungen und hilft deshalb nicht. Ist die Liste in WISO nach Wertstellung sortiert und ohne Filter?";
    g.addText(text, true, fehler ? Color.ERROR : null);
    for (int i = 0; i < Math.min(3, s.spruenge.size()); ++i)
    {
      WisoListe.Sprung x = s.spruenge.get(i);
      g.addText("Lücke in der Datei: In WISO ändert sich der Kontostand zwischen dem " + x.von.format(Hilfe.DATUM) + " und dem " + x.bis.format(Hilfe.DATUM) + " um "
          + Hilfe.euro(x.cent / 100.0) + " mehr, als die Buchungen in der Datei ergeben. Die Kontostände selbst können trotzdem stimmen.", true, Color.ERROR);
    }
    if (s.spruenge.size() > 3)
      g.addText("Solche Stellen gibt es noch " + (s.spruenge.size() - 3) + " weitere Male.", true, Color.ERROR);
  }

  private static String zahlen(WisoAbgleich a)
  {
    List<String> l = new ArrayList<>();
    for (Status x : Status.values())
      if (a.anzahl(x) > 0)
        l.add(x + ": " + a.anzahl(x));
    String t = String.join(", ", l);
    return Character.toUpperCase(t.charAt(0)) + t.substring(1);
  }

  private static void uebernehmen(Stand s) throws Exception
  {
    long neu = s.abgleich.anzahl(Status.NEU);
    long ergaenzt = s.abgleich.anzahl(Status.KATEGORIE);
    long geteilt = s.abgleich.anzahl(Status.AUFTEILEN);
    if (!Hilfe.fragen("Konto: " + s.konto.getLongName() + "\n\n" + neu + " Buchungen einfügen, bei " + ergaenzt
        + " vorhandenen die Kategorie ergänzen und " + geteilt + " vorhandene aufteilen. Das lässt sich nur mit einer Sicherung der Datenbank rückgängig machen.\n\nÜbernehmen?"))
      return;
    // Inzwischen koennen Umsaetze abgerufen worden sein
    s.pruefen();
    if (s.abgleich.anzahl(Status.NEU) != neu || s.abgleich.anzahl(Status.KATEGORIE) != ergaenzt
        || s.abgleich.anzahl(Status.AUFTEILEN) != geteilt)
    {
      GUI.startView(WisoUmsaetze.class, s);
      throw new ApplicationException("Die Umsätze haben sich inzwischen geändert. Bitte die Prüfung noch einmal ansehen.");
    }
    GUI.startView(WisoUmsaetze.class, null);
    Application.getController().start(new BackgroundTask()
    {
      @Override
      public void run(ProgressMonitor m) throws ApplicationException
      {
        m.setStatusText("Umsätze aus WISO werden übernommen");
        String text;
        try
        {
          text = WisoUebernahme.ausfuehren(s.konto, s.abgleich, m);
          Splitkategorie.abgleichen();
        }
        catch (ApplicationException e)
        {
          m.setStatus(ProgressMonitor.STATUS_ERROR);
          m.setStatusText(e.getMessage());
          throw e;
        }
        m.setPercentComplete(100);
        m.setStatus(ProgressMonitor.STATUS_DONE);
        m.setStatusText(text);
        Hilfe.meldung(text);
      }

      @Override
      public void interrupt()
      {
        // Die Uebernahme laeuft in einer Transaktion und wird nicht unterbrochen
      }

      @Override
      public boolean isInterrupted()
      {
        return false;
      }
    });
  }
}
