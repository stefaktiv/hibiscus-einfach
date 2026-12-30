/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Tarif;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehlerart;
import de.willuhn.util.ApplicationException;

/** Liest den Excel-Export eines Zaehlers aus WISO Mein Geld ("Wohnnebenkosten"). */
public final class Wiso
{
  private static final int MAX_BYTES = 50 * 1024 * 1024;
  private static final LocalDate TAG_NULL = LocalDate.of(1899, 12, 30);
  /** Hinter "gas" und "wasser" duerfen nur Woerter stehen, die nicht nach einer Strasse aussehen. */
  private static final Map<Zaehlerart, Pattern> ARTEN = new HashMap<>();
  static
  {
    ARTEN.put(Zaehlerart.EINSPEISUNG, Pattern.compile("einspeis|photovoltaik|\\bpv\\b"));
    ARTEN.put(Zaehlerart.STROM, Pattern.compile("strom(?!str)"));
    ARTEN.put(Zaehlerart.GAS, Pattern.compile("gas(?!s|t)"));
    ARTEN.put(Zaehlerart.WASSER, Pattern.compile("wasser(?!str|weg|gasse)"));
    ARTEN.put(Zaehlerart.WAERME, Pattern.compile("fernwärme|\\bwärme\\b"));
  }

  public String name;
  public Zaehlerart art;
  public final List<Stand> staende = new ArrayList<>();
  public final List<Tarif> tarife = new ArrayList<>();
  /** Zahl der erkannten Zaehlerwechsel. */
  public int wechsel;
  /** Davon Wechsel, bei denen der Verbrauch davor fehlt. */
  public int luecken;
  /** true, wenn in WISO ein Mehrwertsteuersatz hinterlegt ist. */
  public boolean steuer;

  private Wiso()
  {
  }

  /** true, wenn die Bytes wie eine Excel-Datei (.xlsx) aussehen. */
  public static boolean istExcel(byte[] b)
  {
    return b.length > 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
  }

  /** Eine Zeile unter "Verbrauchsdaten". */
  private static class Ablesung
  {
    LocalDate datum;
    double stand;
    Double verbrauch;
    String notiz;
  }

  public static Wiso lesen(byte[] datei) throws ApplicationException
  {
    if (!istExcel(datei))
      throw new ApplicationException("Das ist keine Excel-Datei im Format .xlsx.");
    List<Map<Integer, String>> zeilen;
    try
    {
      zeilen = tabelle(datei);
    }
    catch (Exception e)
    {
      throw new ApplicationException("Die Excel-Datei konnte nicht gelesen werden: " + e.getMessage(), e);
    }

    Wiso w = new Wiso();
    List<Ablesung> ablesungen = new ArrayList<>();
    Map<String, Integer> kopf = null;
    boolean gefunden = false;
    for (Map<Integer, String> z : zeilen)
    {
      if (z.isEmpty())
        continue;
      if (z.containsValue("Datum"))
      {
        kopf = new HashMap<>();
        for (Map.Entry<Integer, String> e : z.entrySet())
          kopf.put(e.getValue().toLowerCase(Locale.GERMAN).replace("ä", "ae"), e.getKey());
        gefunden |= kopf.containsKey("zaehlerstand");
        continue;
      }
      if (kopf == null)
      {
        if (w.name == null)
          w.name = z.values().iterator().next().replaceAll("\\s+", " ");
        continue;
      }
      LocalDate datum = datum(feld(z, kopf, "datum"));
      if (datum == null)
        continue; // Ueberschrift oder Leerzeile
      try
      {
        if (kopf.containsKey("zaehlerstand"))
          ablesungen.add(ablesung(z, kopf, datum));
        else if (kopf.containsKey("preis pro einheit"))
          w.tarif(z, kopf, datum);
      }
      catch (NumberFormatException e)
      {
        throw new ApplicationException("Die Zeile vom " + datum.getDayOfMonth() + "." + datum.getMonthValue() + "." + datum.getYear() + " enthält keine gültige Zahl.");
      }
    }
    if (!gefunden || w.name == null || w.name.isEmpty())
      throw new ApplicationException("Die Datei sieht nicht wie ein Zähler-Export aus WISO Mein Geld aus.");
    if (w.name.length() > 100)
      w.name = w.name.substring(0, 100);
    w.art = art(w.name);
    if (w.art != Zaehlerart.GAS)
      for (Tarif t : w.tarife)
      {
        // Der Faktor rechnet in die Abrechnungseinheit um. Nur Gas hat dafuer eigene Felder.
        t.arbeitspreis *= t.brennwert > 0 ? t.brennwert : 1;
        t.brennwert = 0;
        t.zustandszahl = 0;
      }
    ablesungen.sort(Comparator.comparing((Ablesung a) -> a.datum));
    w.staende(ablesungen);
    return w;
  }

  private static Ablesung ablesung(Map<Integer, String> z, Map<String, Integer> kopf, LocalDate datum)
  {
    Ablesung a = new Ablesung();
    a.datum = datum;
    a.stand = zahl(feld(z, kopf, "zaehlerstand"));
    String v = feld(z, kopf, "verbrauch");
    a.verbrauch = v.isEmpty() ? null : (Double) zahl(v);
    List<String> notiz = new ArrayList<>();
    if (feld(z, kopf, "versorgerablese").equalsIgnoreCase("ja"))
      notiz.add("Versorgerablesung");
    for (String s : new String[] { "notiz", "kennzeichnung", "kennzeichnung (text)" })
      if (!feld(z, kopf, s).isEmpty())
        notiz.add(feld(z, kopf, s));
    String n = String.join("; ", notiz);
    a.notiz = n.isEmpty() ? null : n.substring(0, Math.min(1000, n.length()));
    return a;
  }

  private void tarif(Map<Integer, String> z, Map<String, Integer> kopf, LocalDate datum)
  {
    Tarif t = new Tarif();
    t.ab = datum;
    t.arbeitspreis = zahl(feld(z, kopf, "preis pro einheit"));
    t.grundpreis = zahl(feld(z, kopf, "preis pro jahr"));
    t.abschlag = zahl(feld(z, kopf, "abschlag pro monat"));
    double faktor = zahl(feld(z, kopf, "faktor"));
    // Faktor 1 heisst in WISO "keine Umrechnung"
    if (faktor > 0 && faktor != 1)
    {
      t.brennwert = faktor;
      t.zustandszahl = 1;
    }
    steuer |= zahl(feld(z, kopf, "mwst")) != 0;
    if (tarife.stream().noneMatch(x -> x.ab.equals(datum)))
      tarife.add(t);
  }

  /**
   * WISO kennzeichnet einen Zaehlertausch im Export nicht. Er zeigt sich daran, dass der angegebene
   * Verbrauch nicht zur Differenz der Staende passt.
   */
  private void staende(List<Ablesung> l)
  {
    Ablesung a = null;
    Stand letzter = null;
    for (Ablesung b : l)
    {
      Stand s = new Stand(b.datum, b.stand, false);
      s.notiz = b.notiz;
      if (a != null)
      {
        double differenz = b.stand - a.stand;
        if (a.datum.equals(b.datum) && differenz == 0)
          continue;
        boolean passt = differenz >= 0 && (b.verbrauch == null || Math.abs(b.verbrauch - differenz) < 0.01);
        if (!passt)
        {
          wechsel++;
          double v = b.verbrauch == null ? 0 : b.verbrauch;
          double anfang = Math.round((b.stand - v) * 10000) / 10000.0;
          if (v <= 0 || a.datum.equals(b.datum))
          {
            s.wechsel = true;
            if (!a.datum.equals(b.datum))
              luecken++;
          }
          else if (anfang >= 0 && !letzter.wechsel)
          {
            Stand n = new Stand(a.datum, anfang, true);
            n.notiz = "Beim Import ergänzt: Anfangsstand des neuen Zählers. Das genaue Datum des Tauschs steht nicht in WISO.";
            staende.add(n);
          }
          else
          {
            // Zaehler lief durch Null oder wurde kurz hintereinander getauscht
            Stand n = new Stand(b.datum, a.stand + v, false);
            n.notiz = "Beim Import ergänzt: aus dem Verbrauch in WISO berechneter Endstand.";
            staende.add(n);
            s.wechsel = true;
          }
        }
      }
      staende.add(s);
      letzter = s;
      a = b;
    }
  }

  /** Erraet die Art aus der Bezeichnung. Es zaehlt das letzte passende Wort, weil vorn oft die Adresse steht. */
  static Zaehlerart art(String name)
  {
    Zaehlerart art = Zaehlerart.SONSTIGES;
    int stelle = -1;
    for (Map.Entry<Zaehlerart, Pattern> e : ARTEN.entrySet())
    {
      Matcher m = e.getValue().matcher(name.toLowerCase(Locale.GERMAN));
      while (m.find())
        if (m.start() > stelle)
        {
          stelle = m.start();
          art = e.getKey();
        }
    }
    return art;
  }

  private static String feld(Map<Integer, String> z, Map<String, Integer> kopf, String name)
  {
    Integer i = kopf.get(name);
    return i == null || z.get(i) == null ? "" : z.get(i);
  }

  /** Excel speichert Zahlen mit Punkt. Als Text gespeicherte Zahlen sind deutsch geschrieben. */
  private static double zahl(String s)
  {
    if (s.isEmpty())
      return 0;
    return s.matches("-?[0-9]*\\.?[0-9]+([eE][-+]?[0-9]+)?") ? Double.parseDouble(s) : Csv.zahl(s);
  }

  private static LocalDate datum(String s)
  {
    try
    {
      if (s.matches("\\d+(\\.\\d+)?"))
        return TAG_NULL.plusDays((long) Double.parseDouble(s));
      return Csv.datum(s);
    }
    catch (RuntimeException e)
    {
      return null;
    }
  }

  // ---------------------------------------------------------------- Excel

  /** Erstes Tabellenblatt: je Zeile Spaltennummer und Inhalt, ohne leere Zellen. */
  private static List<Map<Integer, String>> tabelle(byte[] datei) throws Exception
  {
    Map<String, byte[]> teile = new TreeMap<>();
    long summe = 0;
    try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(datei)))
    {
      for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry())
      {
        if (!e.getName().equals("xl/sharedStrings.xml") && !e.getName().matches("xl/worksheets/[^/]+\\.xml"))
          continue;
        byte[] b = in.readNBytes(MAX_BYTES);
        summe += b.length;
        if (summe >= MAX_BYTES)
          throw new IOException("Die Datei ist zu groß.");
        teile.put(e.getName(), b);
      }
    }
    List<String> texte = new ArrayList<>();
    byte[] shared = teile.remove("xl/sharedStrings.xml");
    if (shared != null)
      for (Element si : elemente(xml(shared), "si"))
        texte.add(text(si));
    if (teile.isEmpty())
      throw new IOException("Sie enthält kein Tabellenblatt.");

    List<Map<Integer, String>> l = new ArrayList<>();
    for (Element row : elemente(xml(teile.values().iterator().next()), "row"))
    {
      Map<Integer, String> z = new TreeMap<>();
      int spalte = 0;
      for (Element c : elemente(row, "c"))
      {
        String r = c.getAttribute("r").replaceAll("[^A-Z]", "");
        if (!r.isEmpty())
        {
          spalte = 0;
          for (char x : r.toCharArray())
            spalte = spalte * 26 + x - 'A' + 1;
        }
        else
          spalte++;
        List<Element> v = elemente(c, "v");
        String s = "inlineStr".equals(c.getAttribute("t")) ? text(c) : v.isEmpty() ? "" : v.get(0).getTextContent();
        if ("s".equals(c.getAttribute("t")) && !s.isEmpty())
          s = texte.get(Integer.parseInt(s.trim()));
        if (!s.isBlank())
          z.put(spalte, s.trim());
      }
      l.add(z);
    }
    return l;
  }

  private static Element xml(byte[] b) throws Exception
  {
    DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
    f.setNamespaceAware(true);
    // Keine externen Inhalte nachladen
    f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    return f.newDocumentBuilder().parse(new ByteArrayInputStream(b)).getDocumentElement();
  }

  private static List<Element> elemente(Element e, String name)
  {
    List<Element> l = new ArrayList<>();
    NodeList n = e.getElementsByTagNameNS("*", name);
    for (int i = 0; i < n.getLength(); ++i)
      l.add((Element) n.item(i));
    return l;
  }

  /** Text ohne Lautschrift-Angaben (rPh). */
  private static String text(Element e)
  {
    StringBuilder sb = new StringBuilder();
    for (Element t : elemente(e, "t"))
    {
      Node p = t.getParentNode();
      if (!"rPh".equals(p.getLocalName()))
        sb.append(t.getTextContent());
    }
    return sb.toString();
  }
}
