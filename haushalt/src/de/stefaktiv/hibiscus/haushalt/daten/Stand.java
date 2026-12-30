/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.time.LocalDate;

/** Ein abgelesener Zaehlerstand. */
public class Stand
{
  public int id;
  public int zaehlerId;
  public LocalDate datum;
  public double stand;
  /** true = Anfangsstand eines neu eingebauten Zaehlers. */
  public boolean wechsel;
  public String notiz;

  public Stand()
  {
  }

  public Stand(LocalDate datum, double stand, boolean wechsel)
  {
    this.datum = datum;
    this.stand = stand;
    this.wechsel = wechsel;
  }
}
