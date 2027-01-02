/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;

import de.willuhn.util.ApplicationException;

/** Liest die Antworten von Zinia. Ohne Netzwerk, damit es sich pruefen laesst. */
public final class Antworten
{
  private Antworten()
  {
  }

  public static List<Karte> karten(JsonNode antwort) throws ApplicationException
  {
    List<Karte> l = new ArrayList<>();
    for (JsonNode k : liste(antwort))
    {
      JsonNode stand = k.path("creditDetails").path("currentBalance");
      if (text(k, "id").isEmpty() || text(k, "last4DigitsPan").isEmpty() || !zahl(stand))
        throw new ApplicationException("Zinia beschreibt die Karten anders als erwartet. Vermutlich hat sich die Schnittstelle geändert.");
      // Zinia nennt den offenen Betrag als positive Zahl
      l.add(new Karte(text(k, "id"), text(k, "last4DigitsPan"), -cent(stand)));
    }
    return l;
  }

  /** @return null, wenn der Eintrag nur Punkte betrifft und kein Geld. */
  public static Kartenumsatz umsatz(JsonNode u) throws ApplicationException
  {
    String art = text(u, "transactionTypeCode");
    if (art.isEmpty())
      return null;
    JsonNode euro = null;
    String fremd = "";
    for (JsonNode b : u.path("amounts"))
    {
      if (!zahl(b.path("totalAmount")))
        continue;
      if ("EUR".equals(text(b, "currency")))
        euro = euro == null ? b : euro;
      else if (fremd.isEmpty())
        fremd = String.format(Locale.GERMANY, "%,.2f %s", betrag(b.path("totalAmount")).abs(), text(b, "currency"));
    }
    LocalDate datum = tag(text(u, "dateTime"));
    if (euro == null || datum == null || text(u, "id").isEmpty())
      throw new ApplicationException("Zinia beschreibt die Umsätze anders als erwartet. Vermutlich hat sich die Schnittstelle geändert.");
    LocalDate valuta = tag(text(u, "settlementDate"));
    return new Kartenumsatz(text(u, "id"), datum, valuta == null ? datum : valuta, cent(euro.path("totalAmount")), "C".equalsIgnoreCase(art),
        "AUTHORIZED".equalsIgnoreCase(text(u, "transactionStatusCode")), text(u.path("merchantDetails"), "name"), text(u, "description"), fremd);
  }

  /** Datum mit oder ohne Uhrzeit. Mit Zeitzone zaehlt der Tag an diesem Rechner. */
  static LocalDate tag(String s)
  {
    try
    {
      return OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
    }
    catch (DateTimeException e)
    {
      try
      {
        return s.length() < 10 ? null : LocalDate.parse(s.substring(0, 10));
      }
      catch (DateTimeException f)
      {
        return null;
      }
    }
  }

  static JsonNode liste(JsonNode antwort) throws ApplicationException
  {
    JsonNode l = antwort.path("elements");
    if (!l.isArray())
      throw new ApplicationException("Die Antwort von Zinia enthält keine Liste. Vermutlich hat sich die Schnittstelle geändert.");
    return l;
  }

  static String text(JsonNode n, String feld)
  {
    JsonNode w = n.path(feld);
    return w.isValueNode() && !w.isNull() ? w.asText().trim() : "";
  }

  private static boolean zahl(JsonNode n)
  {
    return n.isNumber() || n.isTextual() && n.asText().matches("-?\\d+(\\.\\d+)?");
  }

  private static BigDecimal betrag(JsonNode n)
  {
    return n.isNumber() ? n.decimalValue() : new BigDecimal(n.asText());
  }

  private static long cent(JsonNode n)
  {
    return betrag(n).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
  }
}
