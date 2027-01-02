/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.willuhn.util.ApplicationException;

/** Liest die QIF-Datei, die WISO Mein Geld fuer ein Konto schreibt. */
public final class Qif
{
  /** Eine Buchung aus WISO oder der Teil einer aufgeteilten Buchung. */
  public static class Satz
  {
    public LocalDate datum;
    /** Wertstellung oder null, wenn WISO nur ein Datum liefert. */
    public LocalDate valuta;
    public long cent;
    /** Kontostand nach der Buchung laut WISO oder null. */
    public Long stand;
    /** So viel Cent liegt der Stand in WISO hier neben der Summe der Buchungen, weil danach in der Datei etwas fehlt. */
    public long versatz;
    /** Zeile in der Excel- oder CSV-Datei oder 0. */
    public int zeile;
    public String name = "";
    /** Verwendungszweck ohne die Angaben, die ein eigenes Feld haben. */
    public String zweck = "";
    public String art;
    /** Voller Pfad oder leer. */
    public List<String> kategorie = List.of();
    public String iban;
    public String bic;
    public String glaeubiger;
    public String mandat;
    public String referenz;
    public String kundenreferenz;
    public String name2;
    public String notiz;
    /** Bei einem Teil: die Notiz aus WISO ohne den Zusatz "Teil 1 von 2". */
    public String eigeneNotiz;
    /** Transaktionscode von PayPal oder null. */
    public String code;
    public List<Satz> teile = List.of();

    /** Die Umsaetze, die daraus in Hibiscus entstehen. */
    public List<Satz> einzeln()
    {
      return teile.isEmpty() ? List.of(this) : teile;
    }
  }

  private static final Pattern KENNUNG =
      Pattern.compile("(?<![A-Za-z])(EREF|KREF|MREF|CRED|DEBT|IBAN|BIC|ABWA|ABWE|SVWZ|PURP|COAM|OAMT|BREF|RREF):\\s*");

  private Qif()
  {
  }

  /** Rohdaten eines Satzes. */
  private static class Roh
  {
    int zeile;
    String datum, betrag, nummer, name, kategorie;
    StringBuilder text;
    final List<String[]> teile = new ArrayList<>(); // Kategorie, Text, Betrag
    /** Feld, das eine umgebrochene Zeile fortsetzt. */
    char zuletzt;
    boolean leer = true;
  }

  /** Alle Buchungen, die aelteste zuerst. */
  public static List<Satz> lesen(String text) throws ApplicationException
  {
    String[] zeilen = text.split("\r?\n|\r");
    List<Satz> l = new ArrayList<>();
    boolean buchungen = false;
    int konten = 0;
    Roh r = new Roh();
    for (int i = 0; i <= zeilen.length; ++i)
    {
      String z = i == zeilen.length ? "^" : zeilen[i];
      if (z.startsWith("!"))
      {
        String s = z.trim().toLowerCase(Locale.ROOT);
        buchungen = s.matches("!type:(bank|cash|ccard|oth [al])");
        if (buchungen && ++konten > 1)
          throw new ApplicationException("Die Datei enthält mehrere Konten. Bitte in WISO jedes Konto einzeln exportieren.");
        r = new Roh();
        continue;
      }
      if (!buchungen)
        continue;
      if (z.trim().equals("^") || i == zeilen.length)
      {
        if (!r.leer)
          l.add(satz(r));
        r = new Roh();
        continue;
      }
      if (z.isBlank())
        continue;
      if (r.leer)
        r.zeile = i + 1;
      r.leer = false;
      feld(r, z, i + 1 < zeilen.length ? zeilen[i + 1] : "");
    }
    if (konten == 0)
      throw new ApplicationException("Das ist keine QIF-Datei. Bitte in WISO unter „Buchungen > Aktionen > Export“ das Format „QIF-Datei“ wählen.");
    if (l.isEmpty())
      throw new ApplicationException("Die Datei enthält keine Buchungen.");
    // WISO schreibt die neueste Buchung zuerst. Innerhalb eines Tages bleibt die Reihenfolge so erhalten.
    if (l.get(0).datum.isAfter(l.get(l.size() - 1).datum))
      Collections.reverse(l);
    l.sort((a, b) -> a.datum.compareTo(b.datum));
    return l;
  }

  private static void feld(Roh r, String z, String danach)
  {
    char c = z.charAt(0);
    String w = z.substring(1).trim();
    switch (c)
    {
      case 'D':
        if (r.datum == null && datum(w) != null)
        {
          r.datum = w;
          r.zuletzt = c;
          return;
        }
        break;
      case 'T':
      case 'U':
        if (r.betrag == null && betrag(w) != null)
        {
          r.betrag = w;
          r.zuletzt = c;
          return;
        }
        if (c == 'U' && w.equals(r.betrag))
          return;
        break;
      case 'P':
        if (r.name == null)
        {
          r.name = w;
          r.zuletzt = c;
          return;
        }
        break;
      case 'N':
        if (r.nummer == null)
        {
          r.nummer = w;
          r.zuletzt = c;
          return;
        }
        break;
      case 'M':
        if (r.text == null)
        {
          r.text = new StringBuilder(w);
          r.zuletzt = c;
          return;
        }
        break;
      case 'L':
        if (r.kategorie == null)
        {
          r.kategorie = w;
          r.zuletzt = c;
          return;
        }
        break;
      case 'S':
        if (danach.startsWith("E") || betragsteil(danach))
        {
          r.teile.add(new String[] { w, "", null });
          r.zuletzt = c;
          return;
        }
        break;
      case 'E':
        if (r.zuletzt == 'S')
        {
          r.teile.get(r.teile.size() - 1)[1] = w;
          r.zuletzt = c;
          return;
        }
        break;
      case '$':
        if ((r.zuletzt == 'S' || r.zuletzt == 'E') && betragsteil(z))
        {
          r.teile.get(r.teile.size() - 1)[2] = w;
          r.zuletzt = c;
          return;
        }
        break;
      case 'C':
        if (w.length() <= 1)
          return;
        break;
      default:
        break;
    }
    // Fortsetzung eines umgebrochenen Textes
    if (r.zuletzt == 'E')
      r.teile.get(r.teile.size() - 1)[1] += " " + z.trim();
    else if (r.zuletzt == 'P')
      r.name += " " + z.trim();
    else
      (r.text == null ? r.text = new StringBuilder() : r.text.append(' ')).append(z.trim());
  }

  private static boolean betragsteil(String z)
  {
    return z.startsWith("$") && betrag(z.substring(1)) != null;
  }

  private static LocalDate datum(String s)
  {
    try
    {
      return Csv.datum(s);
    }
    catch (RuntimeException e)
    {
      return null;
    }
  }

  /** Betrag in Cent. Deutsche Schreibweise, mit oder ohne Tausenderpunkt. */
  static Long betrag(String s)
  {
    String z = s.trim();
    if (z.matches("[+-]?(\\d+|\\d{1,3}(\\.\\d{3})+)(,\\d{1,2})?"))
      z = z.replace(".", "").replace(',', '.');
    else if (!z.matches("[+-]?\\d+\\.\\d{1,2}"))
      return null;
    return Math.round(Double.parseDouble(z) * 100);
  }

  private static Satz satz(Roh r) throws ApplicationException
  {
    if (r.datum == null || r.betrag == null)
      throw new ApplicationException("Die Buchung ab Zeile " + r.zeile + " hat " + (r.datum == null ? "kein lesbares Datum." : "keinen lesbaren Betrag."));
    Satz s = new Satz();
    s.datum = datum(r.datum);
    s.cent = betrag(r.betrag);
    s.name = r.name == null ? "" : r.name;
    s.art = r.nummer == null || r.nummer.isEmpty() || r.nummer.equalsIgnoreCase("Keine Angabe") ? null : r.nummer;
    s.kategorie = pfad(r.kategorie);
    zerlegen(s, r.text == null ? "" : r.text.toString());
    if (r.teile.size() < 2)
    {
      if (r.teile.size() == 1 && s.kategorie.isEmpty())
        s.kategorie = pfad(r.teile.get(0)[0]);
      return s;
    }
    s.teile = new ArrayList<>();
    long rest = s.cent;
    for (String[] t : r.teile)
    {
      Long c = t[2] == null ? null : betrag(t[2]);
      if (c == null)
        throw new ApplicationException("Bei der aufgeteilten Buchung ab Zeile " + r.zeile + " fehlt ein Teilbetrag.");
      s.teile.add(teil(s, c, pfad(t[0]), t[1]));
      rest -= c;
    }
    if (rest != 0)
      s.teile.add(teil(s, rest, List.of(), "Rest ohne Kategorie"));
    beschriften(s);
    return s;
  }

  private static void beschriften(Satz s)
  {
    for (int i = 0; i < s.teile.size(); ++i)
    {
      Satz t = s.teile.get(i);
      t.eigeneNotiz = t.notiz;
      t.notiz = "Teil " + (i + 1) + " von " + s.teile.size() + " einer aufgeteilten Buchung über "
          + String.format(Locale.GERMANY, "%,.2f €", s.cent / 100.0) + (t.notiz == null ? "" : "\n" + t.notiz);
    }
  }

  /** Buchung aus einzeln gelesenen Teilen. Was bei einem Teil fehlt, kommt aus der Gesamtbuchung. */
  static Satz aufgeteilt(Satz vorlage, long cent, List<Satz> teile)
  {
    Satz s = teil(vorlage, cent, List.of(), "");
    s.teile = new ArrayList<>();
    for (Satz x : teile)
    {
      Satz t = teil(s, x.cent, x.kategorie, x.zweck);
      t.name = x.name.isEmpty() ? s.name : x.name;
      t.notiz = x.notiz;
      s.teile.add(t);
    }
    beschriften(s);
    return s;
  }

  private static Satz teil(Satz s, long cent, List<String> kategorie, String text)
  {
    Satz t = new Satz();
    t.datum = s.datum;
    t.valuta = s.valuta;
    t.cent = cent;
    t.name = s.name;
    t.name2 = s.name2;
    t.art = s.art;
    t.iban = s.iban;
    t.bic = s.bic;
    t.glaeubiger = s.glaeubiger;
    t.mandat = s.mandat;
    t.referenz = s.referenz;
    t.kundenreferenz = s.kundenreferenz;
    t.kategorie = kategorie;
    t.zweck = text.isBlank() || s.zweck.contains(text) ? s.zweck : (text + " " + s.zweck).trim();
    return t;
  }

  /** "Haupt:Unter:Weitere". Ein Name in eckigen Klammern ist in QIF ein anderes Konto und keine Kategorie. */
  private static List<String> pfad(String s)
  {
    List<String> l = new ArrayList<>();
    if (s == null || s.startsWith("[") || s.equalsIgnoreCase("Keine"))
      return l;
    for (String x : s.split(":"))
      if (!x.isBlank())
        l.add(x.trim());
    return l;
  }

  /** Uebertraegt IBAN, Mandat usw. aus dem Text in eigene Felder. Was nicht passt, bleibt im Text. */
  static void zerlegen(Satz s, String text)
  {
    Matcher m = KENNUNG.matcher(text);
    if (!m.find())
    {
      s.zweck = text.trim();
      return;
    }
    StringBuilder rest = new StringBuilder(text.substring(0, m.start()).trim());
    boolean weiter = true;
    while (weiter)
    {
      String k = m.group(1);
      int ab = m.end();
      weiter = m.find();
      String w = text.substring(ab, weiter ? m.start() : text.length()).trim();
      String bleibt = uebernehmen(s, k, w);
      if (!bleibt.isEmpty())
        rest.append(rest.length() > 0 ? " " : "").append(bleibt);
    }
    s.zweck = rest.toString();
  }

  private static String uebernehmen(Satz s, String k, String w)
  {
    String alles = k + ": " + w;
    String erstes = w.split("\\s", 2)[0];
    String danach = w.substring(erstes.length()).trim();
    switch (k)
    {
      case "IBAN":
        if (s.iban != null)
          return alles;
        if (istIban(erstes))
        {
          s.iban = erstes;
          return danach;
        }
        if (istIban(w.replace(" ", "")))
        {
          s.iban = w.replace(" ", "");
          return "";
        }
        return alles;
      case "BIC":
        if (s.bic != null || !erstes.matches("[A-Z0-9]{8}([A-Z0-9]{3})?"))
          return alles;
        s.bic = erstes;
        return danach;
      case "CRED":
        if (s.glaeubiger != null || erstes.isEmpty() || erstes.length() > 35)
          return alles;
        s.glaeubiger = erstes;
        return danach;
      case "MREF":
        if (s.mandat != null || w.isEmpty() || w.length() > 100)
          return alles;
        s.mandat = w;
        return "";
      case "EREF":
        if (w.equalsIgnoreCase("NOTPROVIDED"))
          return "";
        if (s.referenz != null || w.isEmpty() || w.length() > 100)
          return alles;
        s.referenz = w;
        return "";
      case "KREF":
        if (w.equalsIgnoreCase("NONREF"))
          return "";
        if (s.kundenreferenz != null || w.isEmpty() || w.length() > 100)
          return alles;
        s.kundenreferenz = w;
        return "";
      case "ABWA":
        if (w.equalsIgnoreCase(s.name))
          return "";
        if (s.name2 != null || w.isEmpty() || w.length() > 255)
          return alles;
        s.name2 = w;
        return "";
      case "SVWZ":
        return w;
      default:
        return alles;
    }
  }

  static boolean istIban(String s)
  {
    if (!s.matches("[A-Z]{2}\\d{2}[A-Z0-9]{11,30}"))
      return false;
    StringBuilder b = new StringBuilder();
    for (char c : (s.substring(4) + s.substring(0, 4)).toCharArray())
      b.append(Character.getNumericValue(c));
    return new BigInteger(b.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
  }
}
