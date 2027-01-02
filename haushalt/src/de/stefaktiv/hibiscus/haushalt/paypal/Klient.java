/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.paypal;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/** Ruft PayPal ueber die aeltere Schnittstelle "NVP" mit API-Signatur ab. Es wird nur gelesen. */
public class Klient
{
  private static final String ADRESSE = "https://api-3t.paypal.com/nvp";
  private static final Duration STUECK = Duration.ofDays(90);

  /** PayPal hat geantwortet, aber die Anfrage abgelehnt. */
  public static class Abgelehnt extends ApplicationException
  {
    private static final long serialVersionUID = 1L;
    public final String code;

    Abgelehnt(String text, String code)
    {
      super(text);
      this.code = code;
    }
  }

  private final Zugang zugang;

  public Klient(Zugang zugang)
  {
    this.zugang = zugang;
  }

  /** @return Stand in Cent oder null, wenn PayPal ihn fuer dieses Konto nicht nennt. */
  public Long stand(String waehrung) throws ApplicationException
  {
    try
    {
      return Nvp.stand(anfrage("GetBalance", Map.of("RETURNALLCURRENCIES", "1")), waehrung);
    }
    catch (Abgelehnt e)
    {
      if (!"10007".equals(e.code))
        throw e;
      Logger.warn("Haushalt: PayPal erlaubt die Abfrage des Kontostands nicht");
      return null;
    }
  }

  /** Alle Zahlungen seit dem Zeitpunkt, auch vorgemerkte und solche in anderen Waehrungen. */
  public List<Nvp.Zahlung> suchen(Instant von) throws ApplicationException
  {
    Map<String, Nvp.Zahlung> l = new LinkedHashMap<>();
    Instant ende = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    for (Instant a = von.truncatedTo(ChronoUnit.SECONDS); a.isBefore(ende); a = a.plus(STUECK))
    {
      Instant b = a.plus(STUECK);
      suchen(a, b.isBefore(ende) ? b : ende, l);
    }
    return new ArrayList<>(l.values());
  }

  private void suchen(Instant von, Instant bis, Map<String, Nvp.Zahlung> l) throws ApplicationException
  {
    Map<String, String> m = anfrage("TransactionSearch", Map.of("STARTDATE", von.toString(), "ENDDATE", bis.toString()));
    long sekunden = Duration.between(von, bis).getSeconds();
    if (Nvp.abgeschnitten(m))
    {
      if (sekunden < 2)
        throw new ApplicationException("PayPal liefert nicht alle Zahlungen vom " + von + ".");
      Instant mitte = von.plusSeconds(sekunden / 2);
      suchen(von, mitte, l);
      suchen(mitte, bis, l);
      return;
    }
    // Zahlungen genau auf der Grenze kommen zweimal
    for (Nvp.Zahlung z : Nvp.zahlungen(m))
      l.putIfAbsent(z.id + z.typ + z.waehrung + z.cent + z.zeit, z);
  }

  /** Artikel, Betreff und Mitteilung. Nicht jede Zahlung hat so etwas, dann ist die Liste leer. */
  public List<String> zweck(Nvp.Zahlung z) throws InterruptedException
  {
    return zweck(z, true);
  }

  private List<String> zweck(Nvp.Zahlung z, boolean nochmal) throws InterruptedException
  {
    try
    {
      return z.id.isEmpty() ? List.of() : Nvp.zweck(anfrage("GetTransactionDetails", Map.of("TRANSACTIONID", z.id)));
    }
    catch (ApplicationException e)
    {
      // Nicht erreichbar, interner Fehler oder zu viele Anfragen: kurz warten und einmal wiederholen
      if (nochmal && (!(e instanceof Abgelehnt) || Set.of("10001", "10014").contains(String.valueOf(((Abgelehnt) e).code))))
      {
        Thread.sleep(2000);
        return zweck(z, false);
      }
      Logger.info("Haushalt: keine Einzelheiten zu einer PayPal-Zahlung: " + e.getMessage());
      return List.of();
    }
  }

  private Map<String, String> anfrage(String methode, Map<String, String> werte) throws ApplicationException
  {
    Map<String, String> m = new LinkedHashMap<>();
    m.put("METHOD", methode);
    m.put("VERSION", "124.0");
    m.put("USER", zugang.benutzer);
    m.put("PWD", zugang.passwort);
    m.put("SIGNATURE", zugang.signatur);
    m.putAll(werte);
    Map<String, String> antwort;
    try
    {
      antwort = Nvp.lesen(senden(Nvp.schreiben(m)));
    }
    catch (IOException e)
    {
      Logger.error("Haushalt: PayPal nicht erreichbar", e);
      throw new ApplicationException("PayPal ist nicht erreichbar: " + e.getMessage(), e);
    }
    String fehler = Nvp.fehler(antwort);
    if (fehler != null)
      throw new Abgelehnt(fehler, antwort.get("L_ERRORCODE0"));
    return antwort;
  }

  private static String senden(String daten) throws IOException
  {
    URL url = new URL(Zugang.EINSTELLUNGEN.getString("adresse", ADRESSE));
    // Die Zugangsdaten gehen nur verschluesselt hinaus, ausser an den eigenen Rechner zum Testen
    if (!"https".equals(url.getProtocol()) && !Set.of("localhost", "127.0.0.1").contains(url.getHost()))
      throw new IOException("Die Adresse muss mit https beginnen");
    HttpURLConnection c = (HttpURLConnection) url.openConnection();
    try
    {
      c.setConnectTimeout(20000);
      c.setReadTimeout(60000);
      c.setInstanceFollowRedirects(false);
      c.setRequestMethod("POST");
      c.setDoOutput(true);
      c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
      try (OutputStream o = c.getOutputStream())
      {
        o.write(daten.getBytes(StandardCharsets.UTF_8));
      }
      if (c.getResponseCode() != 200)
        throw new IOException("Antwort " + c.getResponseCode());
      try (InputStream i = c.getInputStream())
      {
        return new String(i.readAllBytes(), StandardCharsets.UTF_8);
      }
    }
    finally
    {
      c.disconnect();
    }
  }
}
