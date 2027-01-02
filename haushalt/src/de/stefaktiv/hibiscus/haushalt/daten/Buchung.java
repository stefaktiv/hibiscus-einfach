/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.time.LocalDate;

/** Ein gebuchter Umsatz aus Hibiscus. Wird nur gelesen. */
public class Buchung
{
  public int id;
  public int kontoId;
  public LocalDate datum;
  public double betrag;
  public String name;
  public String iban;
  public String zweck;
  public String glaeubiger;
  /** Art der Buchung. */
  public String art;
  public String mandat;
  /** true, wenn der Umsatz beim Einlesen aus WISO als Teil einer Buchung entstanden ist. */
  public boolean ausTeil;
  public LocalDate valuta;
  /** Fest zugeordnete Kategorie oder null. */
  public String kategorieId;
  // Nur beim Abgleich mit WISO gefuellt
  public double saldo;
  public String referenz;
  /** Transaktionscode, bei PayPal eindeutig. */
  public String code;
  /** true, wenn die Kategorie nicht nur ueber eine Regel zugeordnet ist. */
  public boolean kategorieFest;
  /** true, wenn der Umsatz im Plugin aufgeteilt ist. */
  public boolean geteilt;
  // Nur in der Buchungsliste gefuellt
  public boolean vorgemerkt;
  public String notiz;
}
