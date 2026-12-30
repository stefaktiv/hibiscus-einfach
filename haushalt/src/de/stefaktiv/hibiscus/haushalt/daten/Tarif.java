/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.time.LocalDate;

/** Preise und Umrechnung ab einem Datum. */
public class Tarif
{
  public int id;
  public int zaehlerId;
  public LocalDate ab;
  /** Euro je Einheit, bei Gas Euro je kWh. */
  public double arbeitspreis;
  /** Euro im Jahr. */
  public double grundpreis;
  /** Euro im Monat. */
  public double abschlag;
  /** Nur Gas: kWh je m3. 0 = nicht angegeben. */
  public double brennwert;
  /** Nur Gas. 0 = nicht angegeben. */
  public double zustandszahl;
}
