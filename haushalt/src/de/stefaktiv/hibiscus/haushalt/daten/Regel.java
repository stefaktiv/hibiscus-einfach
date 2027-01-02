/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Regel, nach der passende Umsaetze von selbst aufgeteilt werden. Alle ausgefuellten Merkmale muessen passen. */
public class Regel
{
  public int id;
  public String bezeichnung;
  /** Hibiscus-Konto oder null fuer alle. */
  public Integer kontoId;
  public String name;
  public String iban;
  public String glaeubiger;
  public String mandat;
  /** Muss im Verwendungszweck vorkommen. */
  public String suchtext;
  public LocalDate ab = LocalDate.now();
  public boolean aktiv = true;
  public List<Teil> teile = new ArrayList<>();
}
