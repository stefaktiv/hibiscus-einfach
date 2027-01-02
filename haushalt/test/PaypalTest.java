/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.paypal.Abgleich;
import de.stefaktiv.hibiscus.haushalt.paypal.Nvp;
import de.stefaktiv.hibiscus.haushalt.rechnung.Zeichen;

/** Antworten von PayPal lesen und abgleichen, ohne Netzwerk. Alle Daten sind erfunden. */
public class PaypalTest
{
  static int n;

  static void gleich(String was, Object soll, Object ist)
  {
    if (!String.valueOf(soll).equals(String.valueOf(ist)))
      throw new AssertionError(was + ": erwartet " + soll + ", bekommen " + ist);
    n++;
  }

  static Map<String, String> m = new LinkedHashMap<>();

  static void z(String zeit, String typ, String name, String id, String status, String brutto, String gebuehr, String netto, String waehrung)
  {
    int i = 0;
    while (m.containsKey("L_TIMESTAMP" + i)) i++;
    String[] k = { "L_TIMESTAMP", "L_TYPE", "L_NAME", "L_TRANSACTIONID", "L_STATUS", "L_AMT", "L_FEEAMT", "L_NETAMT", "L_CURRENCYCODE" };
    String[] v = { zeit, typ, name, id, status, brutto, gebuehr, netto, waehrung };
    for (int j = 0; j < k.length; j++) m.put(k[j] + i, v[j]);
  }

  public static void main(String[] x) throws Exception
  {
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"));
    Map<String, String> a = Map.of("PWD", "a&b=c ü+%");
    gleich("hin und zurueck", a, Nvp.lesen(Nvp.schreiben(a)));
    gleich("in Ordnung", null, Nvp.fehler(Map.of("ACK", "SuccessWithWarning")));
    gleich("falsche Daten", true, Nvp.fehler(Map.of("ACK", "Failure", "L_ERRORCODE0", "10002", "L_LONGMESSAGE0", "Security header is not valid")).contains("Zugangsdaten nicht"));
    gleich("keine Antwort", true, Nvp.fehler(Nvp.lesen("<html>")).contains("nicht so geantwortet"));
    gleich("Stand", 123456L, Nvp.stand(Map.of("L_AMT0", "5.00", "L_CURRENCYCODE0", "USD", "L_AMT1", "1,234.56", "L_CURRENCYCODE1", "EUR"), "EUR"));
    gleich("Stand deutsch", 123456L, Nvp.stand(Map.of("L_AMT0", "1.234,56", "L_CURRENCYCODE0", "EUR"), "EUR"));
    gleich("kein Stand", null, Nvp.stand(Map.of(), "EUR"));
    gleich("Zweck", "[Tasse, Danke, Rechnung 7]", Nvp.zweck(Map.of("L_NAME0", "Tasse", "L_NAME1", "Tasse", "SUBJECT", "Tasse", "NOTE", "Danke", "INVNUM", "7")));

    z("2026-05-04T08:00:00Z", "Payment", "Laden A", "T5", "Completed", "-20.00", "0.00", "-20.00", "EUR");
    z("2026-05-03T22:30:00Z", "Payment", "Max Muster", "T4", "Completed", "10.00", "-0.60", "9.40", "EUR");
    z("2026-05-02T10:00:01Z", "Currency Conversion (debit)", "To U.S. Dollar", "T3b", "Completed", "-9.00", "", "-9.00", "EUR");
    z("2026-05-02T10:00:01Z", "Currency Conversion (credit)", "From Euro", "T3c", "Completed", "10.00", "", "10.00", "USD");
    z("2026-05-02T10:00:00Z", "Payment", "US Shop", "T3", "Completed", "-10.00", "0.00", "-10.00", "USD");
    z("2026-05-01T10:00:00Z", "Payment", "Laden B", "T2", "Pending", "-5.00", "0.00", "-5.00", "EUR");
    z("2026-05-01T09:00:00Z", "Authorization", "Laden C", "T1", "Completed", "-5.00", "0.00", "-5.00", "EUR");
    z("2026-05-01T08:00:00Z", "Transfer", "Bankkonto", "T0", "Completed", "29.00", "0.00", "29.00", "EUR");
    List<Nvp.Zahlung> g = Abgleich.gebucht(Nvp.zahlungen(m), "EUR");
    gleich("nur gebuchte", "[T0, T3b, T4, T5]", g.stream().map(q -> q.id).toList());
    gleich("Umrechnung", "US Shop -1000", g.get(1).fremd.name + " " + g.get(1).fremd.cent);
    gleich("Tag in Berlin", LocalDate.of(2026, 5, 4), Abgleich.tag(g.get(2).zeit));
    gleich("Staende", "[2900, 2000, 2940, 940]", Arrays.toString(Abgleich.staende(g, 940)));
    gleich("alles neu", 4, Abgleich.neue(g, List.of()).size());
    // T5 mit Code, T4 aus WISO einen Tag frueher, dazu ein fremder Umsatz mit gleichem Betrag vor Wochen
    List<Abgleich.Umsatz> da = List.of(new Abgleich.Umsatz(LocalDate.of(2026, 5, 4), -2000, "T5"), new Abgleich.Umsatz(LocalDate.of(2026, 5, 3), 940, null),
        new Abgleich.Umsatz(LocalDate.of(2026, 4, 1), 2900, null));
    gleich("nur was fehlt", "[T0, T3b]", Abgleich.neue(g, da).stream().map(q -> q.id).toList());
    // Zwei gleiche Zahlungen am selben Tag, eine ist schon da
    m.clear();
    z("2026-05-04T08:00:00Z", "Payment", "Laden", "A", "Completed", "-3.00", "0", "-3.00", "EUR");
    z("2026-05-04T09:00:00Z", "Payment", "Laden", "B", "Completed", "-3.00", "0", "-3.00", "EUR");
    g = Abgleich.gebucht(Nvp.zahlungen(m), "EUR");
    gleich("zweite gleiche bleibt neu", 1, Abgleich.neue(g, List.of(new Abgleich.Umsatz(LocalDate.of(2026, 5, 4), -300, null))).size());
    gleich("abgeschnitten", true, Nvp.abgeschnitten(Map.of("L_TIMESTAMP99", "x")));
    gleich("Emoji", "T-Shirt Łódź → Größe M", Zeichen.sauber("T-Shirt \uD83D\uDC55 Łódź → Größe M\u200D\uFE0F", null));
    gleich("nur Emoji", "", Zeichen.sauber("\uD83C\uDF89\u2764\uFE0F".replace("\u2764", ""), null));
    gleich("latin1", "Lódz ? Größe € á", Zeichen.sauber("Łódź → Größe € a\u0301", java.nio.charset.Charset.forName("windows-1252")));
    gleich("null", null, Zeichen.sauber(null, null));
    System.out.println("PaypalTest: " + n + " Pruefungen bestanden");
  }
}
