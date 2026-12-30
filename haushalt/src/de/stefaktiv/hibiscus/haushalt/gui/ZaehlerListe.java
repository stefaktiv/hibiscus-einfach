/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.FileDialog;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehler;
import de.stefaktiv.hibiscus.haushalt.rechnung.Csv;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbrauch;
import de.stefaktiv.hibiscus.haushalt.rechnung.Zeitraum;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.parts.Button;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.system.Application;
import de.willuhn.util.ApplicationException;

/** Alle Zaehler mit letztem Stand und Verbrauch der letzten zwoelf Monate. */
public class ZaehlerListe extends AbstractView
{
  /** Eine Zeile der Tabelle. */
  public static class Zeile
  {
    final Zaehler z;
    private final Stand letzter;
    private final Zeitraum jahr;

    Zeile(Zaehler z, List<Stand> staende)
    {
      this.z = z;
      Verbrauch v = new Verbrauch(staende, List.of(), z.art);
      this.letzter = staende.isEmpty() ? null : staende.get(staende.size() - 1);
      LocalDate bis = v.letzter();
      this.jahr = bis == null ? null : v.messen(bis.minusYears(1), bis);
    }

    public String getBezeichnung()
    {
      return z.bezeichnung;
    }

    public String getArt()
    {
      return z.art.toString();
    }

    public String getNummer()
    {
      return z.nummer;
    }

    public String getStand()
    {
      return letzter == null ? "" : Hilfe.stand(letzter.stand) + " " + Hilfe.leer(z.einheit);
    }

    public Date getDatum()
    {
      return letzter == null ? null : Hilfe.date(letzter.datum);
    }

    public String getJahr()
    {
      if (jahr == null || jahr.tage == 0)
        return "";
      return Hilfe.menge(jahr.verbrauch, z.einheit) + (jahr.lueckenhaft() ? " (in " + jahr.tage + " Tagen)" : "");
    }

    public String getAktiv()
    {
      return z.aktiv ? "" : "stillgelegt";
    }
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Zähler und Verbrauch");

    List<Zeile> zeilen = new ArrayList<>();
    for (Zaehler z : Datenbank.zaehler())
      zeilen.add(new Zeile(z, Datenbank.staende(z.id)));

    TablePart t = new TablePart(zeilen, c -> {
      if (c instanceof Zeile)
        GUI.startView(ZaehlerDetail.class, ((Zeile) c).z);
    });
    t.addColumn("Zähler", "bezeichnung");
    t.addColumn("Art", "art");
    t.addColumn("Zählernummer", "nummer");
    t.addColumn("Letzter Stand", "stand", null, false, Column.ALIGN_RIGHT);
    t.addColumn("Abgelesen am", "datum", new DateFormatter());
    t.addColumn("Letzte 12 Monate", "jahr", null, false, Column.ALIGN_RIGHT);
    t.addColumn("", "aktiv");
    t.setMulti(false);
    t.setRememberOrder(true);

    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Öffnen", c -> GUI.startView(ZaehlerDetail.class, ((Zeile) c).z), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Löschen...", c -> Hilfe.ausfuehren(() -> loeschen(((Zeile) c).z)), "user-trash-full.png"));
    t.setContextMenu(m);
    t.paint(getParent());

    ButtonArea b = new ButtonArea();
    b.addButton("Alle Stände als CSV speichern...", c -> Hilfe.ausfuehren(this::exportieren), null, false, "document-save.png");
    b.addButton("Aus WISO übernehmen...", c -> Hilfe.ausfuehren(this::wiso), null, false, "document-open.png");
    Button neu = new Button("Neuer Zähler", c -> GUI.startView(ZaehlerDetail.class, new Zaehler()), null, false, "document-new.png");
    b.addButton(neu);
    b.addButton("Zählerstände erfassen", new StaendeErfassenOeffnen(), null, true, "document-properties.png");
    b.paint(getParent());
  }

  private void loeschen(Zaehler z) throws Exception
  {
    int n = Datenbank.staende(z.id).size();
    if (!Hilfe.fragen("Zähler „" + z.bezeichnung + "“ mit " + n + " Zählerständen und allen Preisen endgültig löschen?"))
      return;
    Datenbank.loeschen(z);
    Hilfe.meldung("Zähler gelöscht");
    GUI.startView(ZaehlerListe.class, null);
  }

  private void wiso() throws Exception
  {
    FileDialog d = new FileDialog(GUI.getShell(), SWT.OPEN | SWT.MULTI);
    d.setText("Excel-Dateien aus WISO Mein Geld auswählen");
    d.setFilterExtensions(new String[] { "*.xlsx", "*.*" });
    if (d.open() == null)
      return;
    List<File> l = new ArrayList<>();
    for (String name : d.getFileNames())
      l.add(new File(d.getFilterPath(), name));
    wiso(l);
  }

  private static void wiso(List<File> dateien) throws Exception
  {
    try
    {
      if (Einlesen.wisoDateien(dateien))
        GUI.startView(ZaehlerListe.class, null);
    }
    catch (ApplicationException e)
    {
      // Als Fenster, weil die Statuszeile lange Texte abschneidet
      Application.getCallback().notifyUser(e.getMessage());
    }
  }

  private void exportieren() throws Exception
  {
    FileDialog d = new FileDialog(GUI.getShell(), SWT.SAVE);
    d.setFileName(LocalDateTime.now().format(DateTimeFormatter.ofPattern("uuuu-MM-dd_HH.mm")) + "_zaehlerstaende.csv");
    d.setFilterExtensions(new String[] { "*.csv" });
    d.setOverwrite(true);
    String datei = d.open();
    if (datei != null)
      exportieren(datei);
  }

  private static void exportieren(String datei) throws Exception
  {
    StringBuilder sb = new StringBuilder("\uFEFF").append(Csv.KOPF).append("\r\n");
    int n = 0;
    for (Zaehler z : Datenbank.zaehler())
      for (Stand s : Datenbank.staende(z.id))
      {
        sb.append(Csv.zeile(z, s)).append("\r\n");
        n++;
      }
    Files.write(new File(datei).toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
    Hilfe.meldung(n + " Zählerstände gespeichert");
  }
}
