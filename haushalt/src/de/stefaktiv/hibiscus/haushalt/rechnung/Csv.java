/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehler;
import de.willuhn.util.ApplicationException;

/** Liest und schreibt Zaehlerstaende als CSV. */
public final class Csv
{
  public static final String KOPF = "Zähler;Nummer;Art;Einheit;Datum;Stand;Neuer Zähler;Notiz";
  private static final DateTimeFormatter DATUM = DateTimeFormatter.ofPattern("d.M.uuuu");

  private Csv()
  {
  }

  /** Dekodiert UTF-8, ersatzweise Windows-1252 (uebliche Ausgabe von Excel). */
  public static String text(byte[] b)
  {
    String s;
    try
    {
      s = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString();
    }
    catch (CharacterCodingException e)
    {
      s = new String(b, Charset.forName("windows-1252"));
    }
    return s.startsWith("\uFEFF") ? s.substring(1) : s;
  }

  /**
   * Liest Staende fuer einen Zaehler. Mit Kopfzeile zaehlen die Spaltennamen, sonst gilt: Datum;Stand;Notiz.
   * Gibt es eine Spalte "Zähler", werden nur Zeilen mit dem Namen dieses Zaehlers gelesen.
   */
  public static List<Stand> lesen(String text, Zaehler z) throws ApplicationException
  {
    List<Stand> l = new ArrayList<>();
    int datum = 0, stand = 1, notiz = 2, wechsel = -1, name = -1;
    char trenner = 0;
    int nr = 0;
    for (String zeile : text.split("\r?\n|\r"))
    {
      nr++;
      if (zeile.isBlank())
        continue;
      if (trenner == 0)
      {
        trenner = zeile.indexOf(';') >= 0 ? ';' : zeile.indexOf('\t') >= 0 ? '\t' : ',';
        List<String> k = felder(zeile.toLowerCase(Locale.GERMAN), trenner);
        if (finden(k, "datum", "ablesedatum") >= 0)
        {
          datum = finden(k, "datum", "ablesedatum");
          stand = finden(k, "stand", "zählerstand", "wert");
          notiz = finden(k, "notiz", "bemerkung", "kommentar");
          wechsel = finden(k, "neuer zähler");
          name = finden(k, "zähler");
          if (stand < 0)
            throw new ApplicationException("In der Kopfzeile fehlt die Spalte „Stand“.");
          continue;
        }
      }
      List<String> f = felder(zeile, trenner);
      if (name >= 0 && !feld(f, name).equalsIgnoreCase(z.bezeichnung))
        continue;
      try
      {
        Stand s = new Stand(datum(feld(f, datum)), zahl(feld(f, stand)), feld(f, wechsel).equalsIgnoreCase("ja"));
        s.zaehlerId = z.id;
        s.notiz = feld(f, notiz).isEmpty() ? null : feld(f, notiz);
        l.add(s);
      }
      catch (RuntimeException e)
      {
        throw new ApplicationException("Zeile " + nr + " konnte nicht gelesen werden: " + zeile);
      }
    }
    return l;
  }

  private static int finden(List<String> kopf, String... namen)
  {
    for (String n : namen)
      if (kopf.indexOf(n) >= 0)
        return kopf.indexOf(n);
    return -1;
  }

  private static String feld(List<String> f, int i)
  {
    return i < 0 || i >= f.size() ? "" : f.get(i);
  }

  private static List<String> felder(String zeile, char trenner)
  {
    List<String> l = new ArrayList<>();
    StringBuilder sb = new StringBuilder();
    boolean in = false;
    for (int i = 0; i < zeile.length(); ++i)
    {
      char c = zeile.charAt(i);
      if (c == '"' && in && i + 1 < zeile.length() && zeile.charAt(i + 1) == '"')
      {
        sb.append('"');
        i++;
      }
      else if (c == '"')
        in = !in;
      else if (c == trenner && !in)
      {
        l.add(sb.toString().trim());
        sb.setLength(0);
      }
      else
        sb.append(c);
    }
    l.add(sb.toString().trim());
    return l;
  }

  static LocalDate datum(String s)
  {
    String d = s.split("[ T]")[0];
    if (d.matches("\\d{4}-\\d\\d-\\d\\d"))
      return LocalDate.parse(d);
    if (d.matches("\\d{1,2}\\.\\d{1,2}\\.\\d\\d"))
      d = d.substring(0, d.length() - 2) + "20" + d.substring(d.length() - 2);
    return LocalDate.parse(d, DATUM);
  }

  /** Deutsche Schreibweise. Ein einzelner Punkt vor genau drei Ziffern gilt als Tausenderpunkt. */
  static double zahl(String s)
  {
    String z = s.replaceAll("[^0-9.,-]", "");
    if (z.indexOf(',') >= 0 || z.matches("-?\\d{1,3}(\\.\\d{3})+"))
      z = z.replace(".", "").replace(',', '.');
    return Double.parseDouble(z);
  }

  public static String zeile(Zaehler z, Stand s)
  {
    DecimalFormat zahl = new DecimalFormat("0.####", DecimalFormatSymbols.getInstance(Locale.GERMANY));
    return String.join(";", text(z.bezeichnung), text(z.nummer), text(z.art.toString()), text(z.einheit),
        s.datum.format(DateTimeFormatter.ofPattern("dd.MM.uuuu")), zahl.format(s.stand), s.wechsel ? "ja" : "nein", text(s.notiz));
  }

  private static String text(String s)
  {
    return s == null ? "" : "\"" + s.replace("\"", "\"\"").replaceAll("[\r\n]+", " ") + "\"";
  }
}
