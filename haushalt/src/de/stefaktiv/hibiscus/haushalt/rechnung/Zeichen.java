/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.text.Normalizer;

/** Nimmt Zeichen heraus, an denen das Speichern in MySQL oder MariaDB scheitern kann. */
public final class Zeichen
{
  private Zeichen()
  {
  }

  /** Emojis und ihre unsichtbaren Zusaetze. Aeltere Datenbanken speichern nur Zeichen bis drei Byte. */
  public static String ohneEmoji(String s)
  {
    if (s == null || s.chars().allMatch(c -> c < 0x200D))
      return s;
    StringBuilder b = new StringBuilder();
    s.codePoints().filter(c -> c < 0x10000 && c != 0x200D && !(c >= 0xFE00 && c <= 0xFE0F) && !(c >= 0xD800 && c <= 0xDFFF)).forEach(b::appendCodePoint);
    return b.length() == s.length() ? s : b.toString().replaceAll(" {2,}", " ");
  }

  /** Loest HTML-Schreibweisen wie &amp;amp; auf, die manche Haendler im Namen haben. */
  public static String klartext(String s)
  {
    if (s == null || s.indexOf('&') < 0)
      return s;
    return s.replaceAll("(?i)&quot;", "\"").replaceAll("&#0?39;|(?i)&apos;", "'").replaceAll("(?i)&lt;", "<").replaceAll("(?i)&gt;", ">").replaceAll("(?i)&amp;", "&");
  }

  /** @param ziel Zeichensatz der Datenbank oder null, wenn sie alles ausser Emojis speichern kann. */
  public static String sauber(String s, Charset ziel)
  {
    String t = ohneEmoji(s);
    if (t == null || ziel == null)
      return t;
    CharsetEncoder e = ziel.newEncoder();
    if (e.canEncode(t))
      return t;
    StringBuilder b = new StringBuilder();
    for (char c : Normalizer.normalize(t, Normalizer.Form.NFC).toCharArray())
    {
      // Aus einem Buchstaben mit fremdem Akzent wird der Buchstabe ohne Akzent
      char ohne = e.canEncode(c) ? c : Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0);
      if (c == '\u0141' || c == '\u0142')
        ohne = c == '\u0141' ? 'L' : 'l';
      b.append(e.canEncode(ohne) ? ohne : '?');
    }
    return b.toString();
  }
}
