/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.rechnung.Zeichen;
import de.willuhn.util.ApplicationException;

/** Anfragen und Antworten der PayPal-Schnittstelle "NVP", ohne Netzwerk. */
public final class Nvp
{
  /** Bei diesen Status hat sich auf dem Konto (noch) nichts bewegt. */
  private static final Set<String> OHNE_BEWEGUNG = Set.of("pending", "processing", "denied", "failed", "expired", "voided", "removed", "placed",
      "canceled", "cancelled", "uncleared", "unclaimed", "under review", "held", "created");
  private static final Set<String> KEINE_ZAHLUNG = Set.of("authorization", "order");
  private static final Map<String, String> ARTEN = Map.ofEntries(Map.entry("payment", "Zahlung"), Map.entry("purchase", "Einkauf"), Map.entry("recurring payment", "Wiederkehrende Zahlung"),
      Map.entry("refund", "Erstattung"), Map.entry("reversal", "Rückbuchung"), Map.entry("transfer", "Überweisung"),
      Map.entry("donation", "Spende"), Map.entry("fee", "Gebühr"), Map.entry("fee reversal", "Erstattung einer Gebühr"),
      Map.entry("currency conversion (debit)", "Währungsumrechnung"), Map.entry("currency conversion (credit)", "Währungsumrechnung"));

  /** Eine Zeile aus TransactionSearch. */
  public static class Zahlung
  {
    public Instant zeit;
    public String typ;
    public String name;
    public String email;
    public String id;
    public String status;
    public String waehrung;
    /** Betrag vor Abzug der Gebuehr. */
    public long brutto;
    public long gebuehr;
    /** So viel aendert sich der Kontostand. */
    public long cent;
    /** Zahlung in fremder Waehrung, zu der diese Umrechnung gehoert. */
    public Zahlung fremd;

    /** false bei Vormerkungen, abgelehnten Zahlungen und Reservierungen. */
    public boolean gebucht()
    {
      return cent != 0 && !OHNE_BEWEGUNG.contains(status.toLowerCase(Locale.ROOT).replace('_', ' ').trim())
          && !KEINE_ZAHLUNG.contains(typ.toLowerCase(Locale.ROOT));
    }

    public String art()
    {
      return ARTEN.getOrDefault(typ.toLowerCase(Locale.ROOT), typ);
    }
  }

  private Nvp()
  {
  }

  public static String schreiben(Map<String, String> werte)
  {
    List<String> l = new ArrayList<>();
    werte.forEach((k, v) -> l.add(k + "=" + URLEncoder.encode(v, StandardCharsets.UTF_8)));
    return String.join("&", l);
  }

  public static Map<String, String> lesen(String s)
  {
    Map<String, String> m = new LinkedHashMap<>();
    for (String x : s.split("&"))
    {
      int i = x.indexOf('=');
      if (i > 0)
        m.put(x.substring(0, i), URLDecoder.decode(x.substring(i + 1), StandardCharsets.UTF_8));
    }
    return m;
  }

  /** PayPal liefert hoechstens 100 Zahlungen je Anfrage und warnt dann. */
  public static boolean abgeschnitten(Map<String, String> antwort)
  {
    return "11002".equals(antwort.get("L_ERRORCODE0")) || antwort.containsKey("L_TIMESTAMP99");
  }

  /** @return Meldung fuer den Benutzer oder null, wenn die Anfrage geklappt hat. */
  public static String fehler(Map<String, String> antwort)
  {
    String ack = antwort.getOrDefault("ACK", "");
    if (ack.startsWith("Success") || ack.startsWith("PartialSuccess"))
      return null;
    String code = antwort.getOrDefault("L_ERRORCODE0", "");
    if (ack.isEmpty())
      return "PayPal hat nicht so geantwortet wie erwartet.";
    String text = antwort.getOrDefault("L_LONGMESSAGE0", antwort.getOrDefault("L_SHORTMESSAGE0", "ohne Begründung"));
    if (code.equals("10002") || code.equals("10008"))
      return "PayPal nimmt die Zugangsdaten nicht an (" + code + ": " + text + ").";
    if (code.equals("10007"))
      return "PayPal erlaubt diesen Abruf für dein Konto nicht (" + code + ": " + text + ").";
    return "PayPal meldet einen Fehler (" + code + ": " + text + ").";
  }

  public static List<Zahlung> zahlungen(Map<String, String> m) throws ApplicationException
  {
    List<Zahlung> l = new ArrayList<>();
    for (int i = 0; m.containsKey("L_TIMESTAMP" + i); i++)
    {
      Zahlung z = new Zahlung();
      try
      {
        z.zeit = Instant.parse(m.get("L_TIMESTAMP" + i));
      }
      catch (java.time.format.DateTimeParseException e)
      {
        throw new ApplicationException("PayPal liefert ein unbekanntes Datum: " + m.get("L_TIMESTAMP" + i));
      }
      z.typ = m.getOrDefault("L_TYPE" + i, "").trim();
      z.name = Zeichen.klartext(m.getOrDefault("L_NAME" + i, "")).trim();
      z.email = m.getOrDefault("L_EMAIL" + i, "").trim();
      z.id = m.getOrDefault("L_TRANSACTIONID" + i, "").trim();
      z.status = m.getOrDefault("L_STATUS" + i, "").trim();
      z.waehrung = m.getOrDefault("L_CURRENCYCODE" + i, "").trim();
      z.brutto = cent(m.get("L_AMT" + i));
      z.gebuehr = cent(m.get("L_FEEAMT" + i));
      z.cent = m.getOrDefault("L_NETAMT" + i, "").isBlank() ? z.brutto : cent(m.get("L_NETAMT" + i));
      l.add(z);
    }
    return l;
  }

  /** @return Stand in Cent oder null, wenn es kein Guthaben in dieser Waehrung gibt. */
  public static Long stand(Map<String, String> m, String waehrung)
  {
    for (int i = 0; m.containsKey("L_AMT" + i); i++)
      if (waehrung.equals(m.get("L_CURRENCYCODE" + i)))
        return cent(m.get("L_AMT" + i));
    return null;
  }

  /** Verwendungszweck aus GetTransactionDetails: Artikel, Betreff, Mitteilung, Rechnungsnummer. */
  public static List<String> zweck(Map<String, String> m)
  {
    List<String> l = new ArrayList<>();
    for (int i = 0; m.containsKey("L_NAME" + i); i++)
      dazu(l, m.get("L_NAME" + i), "");
    dazu(l, m.get("SUBJECT"), "");
    dazu(l, m.get("NOTE"), "");
    dazu(l, m.get("INVNUM"), "Rechnung ");
    return l;
  }

  private static void dazu(List<String> l, String text, String davor)
  {
    String s = Zeichen.klartext(text);
    if (s != null && !s.isBlank() && !l.contains(davor + s.trim()))
      l.add(davor + s.trim());
  }

  static long cent(String s)
  {
    if (s == null || s.isBlank())
      return 0;
    // Je nach Land des Kontos stehen Tausendertrennzeichen darin
    String x = s.trim().replace(" ", "");
    if (x.matches(".*,\\d{1,2}"))
      x = x.replace(".", "").replace(',', '.');
    return new BigDecimal(x.replace(",", "")).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
  }
}
