/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

/** Art eines Zaehlers. */
public enum Zaehlerart
{
  STROM("Strom", "kWh"), EINSPEISUNG("Strom-Einspeisung", "kWh"), WASSER("Wasser", "m³"), GAS("Gas", "m³"), WAERME("Fernwärme", "kWh"), SONSTIGES("Sonstiges", "");

  private final String text;
  private final String einheit;

  Zaehlerart(String text, String einheit)
  {
    this.text = text;
    this.einheit = einheit;
  }

  public String getEinheit()
  {
    return einheit;
  }

  @Override
  public String toString()
  {
    return text;
  }
}
