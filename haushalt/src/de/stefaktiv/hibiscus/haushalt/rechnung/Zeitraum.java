/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;

/** Ergebnis fuer einen Zeitraum. "bis" zaehlt nicht mehr mit. */
public class Zeitraum
{
  public LocalDate von;
  public LocalDate bis;
  /** Verbrauch in der Einheit des Zaehlers. */
  public double verbrauch;
  /** Nur Gas: Verbrauch in kWh, sonst null. */
  public Double kwh;
  /** null = kein Preis hinterlegt. */
  public Double kosten;
  /** Zahl der Tage mit bekanntem Verbrauch. */
  public int tage;
  /** Zahl der Tage, die geschaetzt wurden. */
  public int geschaetzt;
  /** true, wenn die Schaetzung den Verlauf des Vorjahres nutzt. */
  public boolean vorjahr;
  /** true, wenn fuer jeden gerechneten Tag ein Preis vorliegt. */
  public boolean preiseVollstaendig = true;

  public int laenge()
  {
    return (int) (bis.toEpochDay() - von.toEpochDay());
  }

  /** true, wenn Tage weder abgelesen noch geschaetzt sind. */
  public boolean lueckenhaft()
  {
    return tage + geschaetzt < laenge();
  }
}
