/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

/** Eine Karte im Zugang von Zinia. */
public class Karte
{
  /** Interne Nummer bei Zinia, nach der sich die Umsaetze den Karten zuordnen lassen. */
  public final String id;
  public final String endziffern;
  /** Stand in Cent. Schulden sind negativ. */
  public final long stand;

  public Karte(String id, String endziffern, long stand)
  {
    this.id = id;
    this.endziffern = endziffern;
    this.stand = stand;
  }

  @Override
  public String toString()
  {
    return "Karte mit den Endziffern " + endziffern;
  }
}
