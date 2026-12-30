/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.time.LocalDate;

/** Eine regelmaessige Zahlung, z.B. Miete oder Versicherung. */
public class Posten
{
  public int id;
  public String bezeichnung;
  /** Erwarteter Betrag, Ausgaben sind negativ. */
  public double betrag;
  /** Abstand der Zahlungen in Monaten: 1, 2, 3, 6 oder 12. */
  public int monate = 1;
  /** Irgendein Tag, an dem die Zahlung faellig war oder ist. Daraus ergeben sich alle anderen. */
  public LocalDate faellig;
  /** Letzter Tag oder null. */
  public LocalDate ende;
  public double toleranzProzent = 15;
  public int toleranzTage = 7;
  /** true = nur zuordnen, wenn der Betrag im Rahmen der Toleranz liegt. */
  public boolean streng;
  /** true = vom Benutzer ausgeblendeter Vorschlag. */
  public boolean ausgeblendet;

  public String name;
  public String iban;
  public String glaeubiger;
  public String mandat;
  /** Muss im Verwendungszweck oder Namen vorkommen, wenn angegeben. */
  public String suchtext;
  public String notiz;

  public double jeMonat()
  {
    return betrag / monate;
  }

  /** Faelligkeit mit Abstand k zum gespeicherten Tag. */
  public LocalDate termin(int k)
  {
    return faellig.plusMonths((long) k * monate);
  }

  public boolean beendet(LocalDate heute)
  {
    return ende != null && ende.isBefore(heute);
  }
}
