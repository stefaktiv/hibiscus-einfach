/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

/** Budget fuer eine Kategorie von Hibiscus. */
public class Budget
{
  public int id;
  public String kategorieId;
  /** Euro je Zeitraum, positiv. */
  public double betrag;
  /** true = je Kalenderjahr, sonst je Monat. */
  public boolean jahr;
}
