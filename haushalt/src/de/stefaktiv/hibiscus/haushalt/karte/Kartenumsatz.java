/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.time.LocalDate;

/** Ein Umsatz der Karte, so wie Zinia ihn liefert. */
public class Kartenumsatz
{
  public final String id;
  public final LocalDate datum;
  public final LocalDate valuta;
  public final long cent;
  public final boolean gutschrift;
  /** Zinia hat den Betrag nur reserviert und noch nicht gebucht. */
  public final boolean vorgemerkt;
  public final String haendler;
  public final String text;
  /** Betrag in fremder Waehrung oder leer. */
  public final String fremd;

  public Kartenumsatz(String id, LocalDate datum, LocalDate valuta, long cent, boolean gutschrift, boolean vorgemerkt, String haendler, String text,
      String fremd)
  {
    this.id = id;
    this.datum = datum;
    this.valuta = valuta;
    this.cent = cent;
    this.gutschrift = gutschrift;
    this.vorgemerkt = vorgemerkt;
    this.haendler = haendler;
    this.text = text;
    this.fremd = fremd;
  }

  public String art()
  {
    return gutschrift ? "Gutschrift" : "Kartenzahlung";
  }

  /** Verwendungszweck. Der Haendler steht schon beim Gegenkonto und wird nur genannt, wenn es sonst nichts gibt. */
  public String zweck()
  {
    String s = text.isEmpty() ? haendler.isEmpty() ? art() : haendler : text;
    return fremd.isEmpty() ? s : s + ", " + fremd;
  }
}
