/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;

/** Erkennt denselben Zahlungspartner, auch wenn der Name anders geschrieben ist. */
public final class Partner
{
  private static final Set<String> FUELLWORTE = new HashSet<>(Arrays.asList("gmbh", "mbh", "ag", "kg", "kgaa", "co", "se", "eg", "ev", "ohg",
      "gbr", "ug", "inc", "ltd", "sarl", "sa", "sca", "cie", "und", "the", "herr", "frau", "firma", "dr"));

  private Partner()
  {
  }

  /** Kleinbuchstaben, Umlaute aufgeloest, ohne Sonderzeichen. */
  public static String norm(String s)
  {
    if (s == null)
      return "";
    String n = s.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    return Normalizer.normalize(n, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+", " ").trim();
  }

  /** Wie norm(), aber ohne Leerzeichen. Banken trennen Verwendungszwecke mitten im Wort. */
  public static String eng(String s)
  {
    return norm(s).replace(" ", "");
  }

  /** Bedeutsame Woerter des Namens. */
  static Set<String> worte(String name)
  {
    Set<String> l = new TreeSet<>();
    for (String w : norm(name).split(" "))
      if (w.length() > 1 && !FUELLWORTE.contains(w) && !w.matches("\\d+"))
        l.add(w);
    if (l.isEmpty() && !eng(name).isEmpty())
      l.add(eng(name)); // z.B. "1&1"
    return l;
  }

  /** Der Name ohne Rechtsform und Fuellworte, zusammengeschrieben. Auch einzelne Buchstaben zaehlen, zum Beispiel bei "A&B". */
  static String kern(String name)
  {
    StringBuilder b = new StringBuilder();
    for (String w : norm(name).split(" "))
      if (!FUELLWORTE.contains(w))
        b.append(w);
    return b.toString();
  }

  static String schluessel(String name)
  {
    return String.join(" ", worte(name));
  }

  /** true, wenn alle Woerter des kuerzeren Namens im laengeren vorkommen. Abgeschnittene Woerter zaehlen mit. */
  static boolean namePasst(String a, String b)
  {
    Set<String> x = worte(a);
    Set<String> y = worte(b);
    if (x.isEmpty() || y.isEmpty())
      return false;
    if (x.equals(y))
      return true;
    Set<String> kurz = x.size() <= y.size() ? x : y;
    Set<String> lang = kurz == x ? y : x;
    int laenge = 0;
    for (String w : kurz)
    {
      if (lang.stream().noneMatch(l -> l.equals(w) || (Math.min(l.length(), w.length()) >= 5 && (l.startsWith(w) || w.startsWith(l)))))
        return false;
      laenge += w.length();
    }
    return laenge >= 4;
  }

  static boolean gleich(String a, String b)
  {
    return !eng(a).isEmpty() && eng(a).equals(eng(b));
  }

  /**
   * Wie sicher die Buchung vom Partner des Postens kommt.
   * 0 = gar nicht, 1 = Name, 2 = IBAN, 3 = Glaeubiger-ID, 4 = auch das Mandat.
   */
  static int treffer(Posten p, Buchung b)
  {
    if (p.betrag * b.betrag <= 0)
      return 0;
    if (!eng(p.suchtext).isEmpty() && !eng(b.zweck).contains(eng(p.suchtext)) && !eng(b.name).contains(eng(p.suchtext)))
      return 0;
    if (gleich(p.glaeubiger, b.glaeubiger))
      return gleich(p.mandat, b.mandat) ? 4 : 3;
    if (gleich(p.iban, b.iban))
      return 2;
    if (namePasst(p.name, b.name))
      return 1;
    // Nur ein Suchtext, sonst nichts angegeben
    boolean ohne = eng(p.glaeubiger).isEmpty() && eng(p.iban).isEmpty() && eng(p.name).isEmpty();
    return ohne && !eng(p.suchtext).isEmpty() ? 1 : 0;
  }
}
