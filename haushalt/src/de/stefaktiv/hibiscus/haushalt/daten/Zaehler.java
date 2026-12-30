/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

/** Ein Zaehler, z.B. Strom oder Gas. */
public class Zaehler
{
  public int id;
  public String bezeichnung;
  public Zaehlerart art = Zaehlerart.STROM;
  public String einheit = Zaehlerart.STROM.getEinheit();
  public String nummer;
  /** Monat, in dem das Abrechnungsjahr beginnt (1-12). */
  public int abrechnungsmonat = 1;
  /** ID der Hibiscus-Kategorie mit den Abschlaegen oder null. */
  public String kategorieId;
  public boolean aktiv = true;
  public String notiz;
}
