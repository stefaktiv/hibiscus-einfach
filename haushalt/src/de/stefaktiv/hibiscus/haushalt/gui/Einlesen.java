/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Tarif;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehler;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehlerart;
import de.stefaktiv.hibiscus.haushalt.rechnung.Csv;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbrauch;
import de.stefaktiv.hibiscus.haushalt.rechnung.Wiso;
import de.willuhn.util.ApplicationException;

/** Uebernimmt Zaehlerstaende aus Dateien. */
final class Einlesen
{
  private final Zaehler z;
  private final List<Stand> neu = new ArrayList<>();
  private final List<Tarif> preise = new ArrayList<>();
  private int doppelt = 0;
  private Wiso wiso;

  private Einlesen(Zaehler z)
  {
    this.z = z;
  }

  /** CSV- oder WISO-Datei fuer einen vorhandenen Zaehler. Liefert false, wenn der Benutzer abbricht. */
  static boolean inZaehler(String datei, Zaehler z) throws Exception
  {
    byte[] b = Files.readAllBytes(new File(datei).toPath());
    Einlesen e = new Einlesen(z);
    if (Wiso.istExcel(b))
      e.wiso(Wiso.lesen(b));
    else
      e.staende(Csv.lesen(Csv.text(b), z));
    if (e.neu.isEmpty() && e.preise.isEmpty())
      throw new ApplicationException("Die Datei enthält keine neuen Zählerstände für diesen Zähler.");
    return speichern(List.of(e));
  }

  /** Eine oder mehrere WISO-Dateien. Zaehler, die es noch nicht gibt, werden angelegt. */
  static boolean wisoDateien(List<File> dateien) throws Exception
  {
    List<Einlesen> l = new ArrayList<>();
    List<Zaehler> vorhanden = new ArrayList<>(Datenbank.zaehler());
    for (File f : dateien)
    {
      try
      {
        Wiso w = Wiso.lesen(Files.readAllBytes(f.toPath()));
        if (l.stream().anyMatch(x -> x.z.bezeichnung.equalsIgnoreCase(w.name)))
          throw new ApplicationException("Den Zähler „" + w.name + "“ hast du doppelt ausgewählt.");
        Zaehler z = vorhanden.stream().filter(x -> x.bezeichnung.equalsIgnoreCase(w.name)).findFirst().orElse(null);
        if (z == null)
        {
          z = new Zaehler();
          z.bezeichnung = w.name;
          z.art = w.art;
          z.einheit = w.art.getEinheit();
        }
        Einlesen e = new Einlesen(z);
        e.wiso(w);
        l.add(e);
      }
      catch (ApplicationException e)
      {
        throw new ApplicationException(f.getName() + ": " + e.getMessage(), e);
      }
    }
    if (l.stream().allMatch(e -> e.z.id != 0 && e.neu.isEmpty() && e.preise.isEmpty()))
      throw new ApplicationException("Die Zählerstände sind alle schon vorhanden.");
    return speichern(l);
  }

  private void wiso(Wiso w) throws ApplicationException
  {
    wiso = w;
    staende(w.staende);
    List<Tarif> alt = z.id == 0 ? List.of() : Datenbank.tarife(z.id);
    for (Tarif t : w.tarife)
      if (alt.stream().noneMatch(x -> x.ab.equals(t.ab)))
        preise.add(t);
  }

  private void staende(List<Stand> gelesen) throws ApplicationException
  {
    List<Stand> alle = new ArrayList<>(z.id == 0 ? List.of() : Datenbank.staende(z.id));
    gelesen.sort(Comparator.comparing((Stand s) -> s.datum).thenComparing(s -> s.wechsel));
    for (Stand s : gelesen)
    {
      if (alle.stream().anyMatch(x -> x.datum.equals(s.datum) && x.wechsel == s.wechsel))
      {
        doppelt++;
        continue;
      }
      String fehler = Verbrauch.pruefen(alle, s);
      if (fehler != null)
        throw new ApplicationException("Stand vom " + s.datum.format(Hilfe.DATUM) + ": " + fehler + " Es wurde nichts übernommen.");
      alle.add(s);
      neu.add(s);
    }
  }

  private String beschreibung()
  {
    StringBuilder sb = new StringBuilder();
    if (wiso != null)
      sb.append(z.bezeichnung).append(z.id == 0 ? " (neuer Zähler, Art: " + z.art + ")" : " (vorhandener Zähler)").append("\n");
    sb.append(neu.size()).append(" Zählerstände");
    if (!neu.isEmpty())
      sb.append(" vom ").append(neu.get(0).datum.format(Hilfe.DATUM)).append(" bis ").append(neu.get(neu.size() - 1).datum.format(Hilfe.DATUM));
    if (!preise.isEmpty())
      sb.append(", Preise ab ").append(preise.get(0).ab.format(Hilfe.DATUM));
    sb.append(".");
    if (doppelt > 0)
      sb.append(" ").append(doppelt).append(" Stände sind schon erfasst und bleiben unverändert.");
    if (wiso == null)
      return sb.toString();
    if (wiso.wechsel > 0)
      sb.append(" ").append(wiso.wechsel).append("-mal Zählertausch erkannt.");
    if (wiso.luecken > 0)
      sb.append(" Zwischen dem letzten Stand davor und dem Tausch fehlt ").append(wiso.luecken).append("-mal die Menge.");
    if (z.art == Zaehlerart.GAS && preise.stream().anyMatch(t -> t.brennwert <= 0))
      sb.append(" Für die Kosten fehlen noch Brennwert und Zustandszahl.");
    if (wiso.steuer)
      sb.append(" In WISO ist Mehrwertsteuer eingetragen. Prüfe, ob die Preise brutto sind.");
    return sb.toString();
  }

  private static boolean speichern(List<Einlesen> l) throws ApplicationException
  {
    StringBuilder sb = new StringBuilder();
    int n = 0;
    for (Einlesen e : l)
    {
      sb.append(e.beschreibung()).append("\n\n");
      n += e.neu.size();
    }
    if (!Hilfe.fragen(sb.append("Übernehmen?").toString()))
      return false;
    List<Datenbank.Paket> pakete = new ArrayList<>();
    for (Einlesen e : l)
      pakete.add(new Datenbank.Paket(e.z, e.neu, e.preise));
    Datenbank.uebernehmen(pakete);
    Hilfe.meldung(n + " Zählerstände übernommen");
    return true;
  }
}
