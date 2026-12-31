/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;

/** Liest Tabellen aus Excel (.xlsx) oder CSV: je Zeile Spaltennummer und Inhalt, ohne leere Zellen. */
final class Tabelle
{
  private static final long MAX_BYTES = 400L * 1024 * 1024;
  private static final LocalDate TAG_NULL = LocalDate.of(1899, 12, 30);

  private Tabelle()
  {
  }

  /** Erstes Tabellenblatt. Wird fortlaufend gelesen, damit auch grosse Dateien in den Speicher passen. */
  static List<Map<Integer, String>> excel(byte[] datei) throws Exception
  {
    String blatt = null;
    boolean texte = false;
    try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(datei)))
    {
      for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry())
      {
        texte |= e.getName().equals("xl/sharedStrings.xml");
        if (e.getName().matches("xl/worksheets/[^/]+\\.xml") && (blatt == null || e.getName().compareTo(blatt) < 0))
          blatt = e.getName();
      }
    }
    if (blatt == null)
      throw new IOException("Sie enthält kein Tabellenblatt.");
    List<String> t = new ArrayList<>();
    if (texte)
      teil(datei, "xl/sharedStrings.xml", r -> t.add(text(r, "si")), "si");
    List<Map<Integer, String>> l = new ArrayList<>();
    teil(datei, blatt, r -> l.add(zeile(r, t)), "row");
    return l;
  }

  private interface Leser
  {
    void lesen(XMLStreamReader r) throws Exception;
  }

  private static void teil(byte[] datei, String name, Leser leser, String element) throws Exception
  {
    try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(datei)))
    {
      ZipEntry e = in.getNextEntry();
      while (!e.getName().equals(name))
        e = in.getNextEntry();
      XMLInputFactory f = XMLInputFactory.newInstance();
      // Keine externen Inhalte nachladen
      f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
      f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
      XMLStreamReader r = f.createXMLStreamReader(new Begrenzt(in));
      while (r.hasNext())
        if (r.next() == XMLStreamConstants.START_ELEMENT && r.getLocalName().equals(element))
          leser.lesen(r);
    }
  }

  /** Schuetzt vor Dateien, die sich beim Entpacken aufblaehen. */
  private static class Begrenzt extends InputStream
  {
    private final InputStream in;
    private long summe = 0;

    Begrenzt(InputStream in)
    {
      this.in = in;
    }

    private int zaehlen(int n) throws IOException
    {
      summe += Math.max(0, n);
      if (summe > MAX_BYTES)
        throw new IOException("Die Datei ist zu groß.");
      return n;
    }

    @Override
    public int read() throws IOException
    {
      int b = in.read();
      zaehlen(b < 0 ? 0 : 1);
      return b;
    }

    @Override
    public int read(byte[] b, int ab, int laenge) throws IOException
    {
      return zaehlen(in.read(b, ab, laenge));
    }
  }

  private static Map<Integer, String> zeile(XMLStreamReader r, List<String> texte) throws Exception
  {
    Map<Integer, String> z = new TreeMap<>();
    int spalte = 0;
    while (true)
    {
      int x = r.next();
      if (x == XMLStreamConstants.END_ELEMENT && r.getLocalName().equals("row"))
        return z;
      if (x != XMLStreamConstants.START_ELEMENT || !r.getLocalName().equals("c"))
        continue;
      String ort = r.getAttributeValue(null, "r");
      String art = r.getAttributeValue(null, "t");
      if (ort == null)
        spalte++;
      else
      {
        spalte = 0;
        for (char c : ort.replaceAll("[^A-Z]", "").toCharArray())
          spalte = spalte * 26 + c - 'A' + 1;
      }
      String s = text(r, "c");
      if ("s".equals(art) && !s.isBlank())
        s = texte.get(Integer.parseInt(s.trim()));
      if (!s.isBlank())
        z.put(spalte, s.trim());
    }
  }

  /** Inhalt von v und t bis zum Ende des Elements, ohne Formeln und Lautschrift. */
  private static String text(XMLStreamReader r, String ende) throws Exception
  {
    StringBuilder sb = new StringBuilder();
    boolean lautschrift = false;
    boolean an = false;
    while (true)
    {
      int x = r.next();
      String n = r.hasName() ? r.getLocalName() : "";
      if (x == XMLStreamConstants.END_ELEMENT && n.equals(ende))
        return sb.toString();
      if (n.equals("rPh"))
        lautschrift = x == XMLStreamConstants.START_ELEMENT;
      else if (n.equals("v") || n.equals("t"))
        an = x == XMLStreamConstants.START_ELEMENT;
      else if (an && !lautschrift && r.hasText())
        sb.append(r.getText());
    }
  }

  static List<Map<Integer, String>> csv(String text)
  {
    String kopf = text.split("\r?\n|\r", 2)[0];
    char trenner = kopf.indexOf(';') >= 0 ? ';' : kopf.indexOf('\t') >= 0 ? '\t' : ',';
    List<Map<Integer, String>> l = new ArrayList<>();
    Map<Integer, String> z = new TreeMap<>();
    StringBuilder sb = new StringBuilder();
    boolean in = false;
    int spalte = 1;
    for (int i = 0; i <= text.length(); ++i)
    {
      char c = i == text.length() ? '\n' : text.charAt(i);
      if (c == '"' && in && i + 1 < text.length() && text.charAt(i + 1) == '"')
      {
        sb.append('"');
        i++;
      }
      else if (c == '"' && (in || sb.toString().isBlank()))
        in = !in;
      else if ((c == trenner || c == '\n' || c == '\r') && !in || i == text.length())
      {
        if (!sb.toString().isBlank())
          z.put(spalte, sb.toString().trim());
        sb.setLength(0);
        spalte++;
        if (c != trenner)
        {
          l.add(z);
          z = new TreeMap<>();
          spalte = 1;
        }
      }
      else
        sb.append(c);
    }
    return l;
  }

  /** Excel speichert Zahlen mit Punkt. Als Text gespeicherte Zahlen sind deutsch geschrieben. */
  static double zahl(String s)
  {
    if (s.isEmpty())
      return 0;
    return s.matches("-?[0-9]*\\.?[0-9]+([eE][-+]?[0-9]+)?") ? Double.parseDouble(s) : Csv.zahl(s);
  }

  static LocalDate datum(String s)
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
}
