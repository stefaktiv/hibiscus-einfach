/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

/** Teil eines aufgeteilten Umsatzes. Der Umsatz selbst bleibt in Hibiscus unveraendert. */
public class Teil
{
  public long cent;
  /** ID der Hibiscus-Kategorie oder null. */
  public String kategorieId;
  public String notiz;
  /** Nur in einer Regel: nimmt auf, was nach den festen Betraegen uebrig bleibt. */
  public boolean rest;

  public Teil(long cent, String kategorieId, String notiz)
  {
    this.cent = cent;
    this.kategorieId = kategorieId;
    this.notiz = notiz;
  }
}
