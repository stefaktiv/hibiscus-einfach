/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.karte;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Eine Sitzung bei Zinia (Openbank Pay, Santander), der Bank hinter der Amazon Visa. Es wird nur gelesen. Die Schnittstelle ist die der
 * Internetseite, Zinia beschreibt sie nicht oeffentlich.
 */
public class Sitzung implements AutoCloseable
{
  private static final String ADRESSE = "https://api.prod.cb.amazon.zinia.de";
  private static final String ANMELDUNG = "/cb-api-auth/authentication/";
  private static final String KARTEN = "/cb-api-cards/v3/cards?getMenus=EXPANDED&cardStatusCode=ACTIVE,INACTIVE,LOCKED,TEMPORARILY_BLOCKED,BLOCKED,CANCELED";
  private static final String UMSAETZE = "/cb-api-cards/v4/cards/transactions?limit=25&epp=true&cursor=";
  /** Aeltere Umsaetze gibt Zinia erst nach einem Code heraus, der per SMS kommt. */
  public static final int TAGE_OHNE_CODE = 89;
  private static final int SEITEN = 1000;
  private static final ObjectMapper JSON = new ObjectMapper();

  /** Fragt den Benutzer nach dem Code aus der SMS. */
  public interface Rueckfrage
  {
    /** @return null oder leer, wenn der Benutzer abbricht. */
    String code(String wofuer) throws ApplicationException;
  }

  /** Zinia nimmt E-Mail-Adresse oder PIN nicht an. */
  public static class Abgelehnt extends ApplicationException
  {
    private static final long serialVersionUID = 1L;

    Abgelehnt(String text)
    {
      super(text);
    }
  }

  private static class Antwort
  {
    int status;
    JsonNode inhalt = MissingNode.getInstance();

    boolean codeVerlangt()
    {
      return status == 403 && !Antworten.text(inhalt, "otpId").isEmpty();
    }
  }

  private final Rueckfrage rueckfrage;
  private String schluessel;

  public Sitzung(String email, String pin, Rueckfrage rueckfrage) throws ApplicationException
  {
    this.rueckfrage = rueckfrage;
    if (email == null || !email.contains("@"))
      throw new ApplicationException("Bitte die E-Mail-Adresse eingeben, mit der du dich bei Openbank Pay (Zinia) anmeldest.");
    if (pin == null || !pin.matches("\\d{4}"))
      throw new ApplicationException("Die PIN besteht aus 4 Ziffern.");

    ObjectNode frage = JSON.createObjectNode().put("documentType", "email").put("username", email);
    Antwort stellen = senden(ANMELDUNG + "users/password-positions", frage, Map.of());
    if (stellen.status / 100 == 4 && stellen.status != 403 && stellen.status != 429)
      throw new Abgelehnt("Zinia kennt diese E-Mail-Adresse nicht oder hat den Zugang gesperrt (Antwort " + stellen.status + ").");
    pruefen(stellen, "Anmeldung");

    // Zinia nennt, welche Stellen der PIN in welcher Reihenfolge gefragt sind
    StringBuilder ziffern = new StringBuilder();
    for (JsonNode n : stellen.inhalt.path("positions"))
    {
      int stelle = n.asInt();
      if (stelle < 1 || stelle > pin.length())
        throw new ApplicationException("Zinia fragt nach einer Stelle der PIN, die es nicht gibt. Vermutlich hat sich die Anmeldung geändert.");
      ziffern.append(pin.charAt(stelle - 1));
    }
    if (ziffern.length() == 0)
      throw new ApplicationException("Zinia fragt nicht nach der PIN. Vermutlich hat sich die Anmeldung geändert.");

    ObjectNode daten = JSON.createObjectNode();
    daten.put("documentType", "email").put("username", email).put("language", "de-DE").put("isRememberMe", false);
    daten.put("password", ziffern.toString()).set("passwordPosition", stellen.inhalt.path("positions"));
    daten.putNull("customerSessionId");
    daten.putObject("deviceInformation").put("deviceUUID", Kartenzugang.geraet()).putObject("webDeviceInfo").put("version", "Hibiscus Haushalt");
    Antwort a = mitCode(ANMELDUNG + "login", daten, "die Anmeldung");
    // Eine 403 ohne weitere Angaben kann auch von einer Schutzeinrichtung davor kommen und sagt nichts ueber die PIN
    if (a.status / 100 == 4 && a.status != 429 && (a.status != 403 || a.inhalt.isObject()))
      throw new Abgelehnt("Zinia hat die Anmeldung abgelehnt (Antwort " + a.status + "). Bitte E-Mail-Adresse und PIN prüfen. Nach mehreren Versuchen "
          + "mit falscher PIN kann Zinia den Zugang sperren.");
    pruefen(a, "Anmeldung");
    schluessel = Antworten.text(a.inhalt, "accessToken");
    if (schluessel.isEmpty())
      throw new ApplicationException("Zinia hat die Anmeldung nicht abgeschlossen. Vermutlich hat sich die Anmeldung geändert.");
  }

  public List<Karte> karten() throws ApplicationException
  {
    return Antworten.karten(pruefen(senden(KARTEN, null, Map.of()), "Abruf der Karten"));
  }

  /** Umsaetze der Karte ab diesem Tag, die neuesten zuerst. */
  public List<Kartenumsatz> umsaetze(Karte karte, LocalDate von, Runnable abbruch) throws ApplicationException
  {
    Map<String, Kartenumsatz> l = new LinkedHashMap<>();
    boolean alte = false;
    String zeiger = "";
    for (int seite = 0; seite < SEITEN; seite++)
    {
      abbruch.run();
      JsonNode antwort = pruefen(senden(seite(zeiger, alte), null, Map.of()), "Abruf der Umsätze");
      boolean nurFruehere = true;
      for (JsonNode n : Antworten.liste(antwort))
      {
        Kartenumsatz u = Antworten.umsatz(n);
        LocalDate tag = u == null ? Antworten.tag(Antworten.text(n, "dateTime")) : u.datum;
        if (tag != null && !tag.isBefore(von))
        {
          nurFruehere = false;
          // Zinia liefert die Umsaetze aller Karten zusammen
          if (u != null && karte.id.equals(Antworten.text(n, "cardId")))
            l.put(u.id, u);
        }
      }
      if (nurFruehere && antwort.path("elements").size() > 0)
        return new ArrayList<>(l.values());

      JsonNode angaben = antwort.path("metadata");
      if (angaben.path("hasPendingRecords").asBoolean())
      {
        if (!von.isBefore(LocalDate.now().minusDays(TAGE_OHNE_CODE)))
          return new ArrayList<>(l.values());
        if (alte)
          throw new ApplicationException("Zinia gibt die älteren Umsätze trotz des Codes nicht heraus. Bitte später noch einmal versuchen.");
        pruefen(mitCode(seite(zeiger, true), null, "Umsätze, die älter als 90 Tage sind"), "Freigabe der älteren Umsätze");
        // Nach der Freigabe beginnt die Liste von vorn
        alte = true;
        zeiger = "";
        l.clear();
        continue;
      }
      String weiter = Antworten.text(angaben, "nextCursor");
      if (weiter.isEmpty() || weiter.equals(zeiger))
        return new ArrayList<>(l.values());
      zeiger = weiter;
    }
    throw new ApplicationException("Zinia liefert ungewöhnlich viele Umsätze. Bitte „Umsätze ab“ auf einen späteren Tag stellen.");
  }

  private static String seite(String zeiger, boolean alte)
  {
    return UMSAETZE + URLEncoder.encode(zeiger, StandardCharsets.UTF_8) + (alte ? "&includeAllRecords=true" : "");
  }

  /** Abmelden. Klappt das nicht, endet die Sitzung bei Zinia nach wenigen Minuten von selbst. */
  @Override
  public void close()
  {
    try
    {
      Antwort a = senden(ANMELDUNG + "logout", JSON.createObjectNode().put("accessToken", schluessel), Map.of());
      if (a.status / 100 != 2)
        Logger.warn("Haushalt: Abmelden bei Zinia nicht bestaetigt, Antwort " + a.status);
    }
    catch (ApplicationException e)
    {
      Logger.warn("Haushalt: Abmelden bei Zinia fehlgeschlagen: " + e.getMessage());
    }
  }

  /** Schickt die Anfrage. Verlangt Zinia dafuer einen Code aus einer SMS, wird er erfragt, bestaetigt und die Anfrage wiederholt. */
  private Antwort mitCode(String pfad, ObjectNode daten, String wofuer) throws ApplicationException
  {
    Antwort a = senden(pfad, daten, Map.of());
    if (!a.codeVerlangt())
      return a;
    String code = rueckfrage.code(wofuer);
    if (code == null || code.isBlank())
      throw new ApplicationException("Ohne den Code aus der SMS geht es nicht weiter. Es wurde nichts geändert.");
    Map<String, String> vorgang = Map.of("progressId", Antworten.text(a.inhalt, "progressId"));
    ObjectNode antwort = JSON.createObjectNode().put("id", Antworten.text(a.inhalt, "otpId")).put("value", code.trim());
    Antwort b = senden("/mb-api-sss-authr/authorize/otp/verify", antwort, vorgang);
    if (b.status / 100 != 2 || !"None".equals(Antworten.text(b.inhalt, "nextChallengeType")))
      throw new ApplicationException("Zinia hat den Code aus der SMS nicht angenommen (Antwort " + b.status + ").");
    return senden(pfad, daten, vorgang);
  }

  /** Die Meldungen nennen nur den Status, denn in den Antworten koennen persoenliche Angaben stehen. */
  private static JsonNode pruefen(Antwort a, String schritt) throws ApplicationException
  {
    if (a.status == 429)
      throw new ApplicationException("Zinia nimmt gerade keine weiteren Anfragen an. Bitte später noch einmal versuchen.");
    if (a.status != 200)
      throw new ApplicationException("Zinia: " + schritt + " nicht möglich (Antwort " + a.status + ")."
          + (a.status == 401 ? " Die Sitzung ist abgelaufen, bitte noch einmal abrufen." : ""));
    if (!a.inhalt.isObject())
      throw new ApplicationException("Zinia: " + schritt + " nicht möglich, die Antwort ist nicht lesbar.");
    return a.inhalt;
  }

  /** @param daten null, wenn nur etwas abgefragt wird. */
  private Antwort senden(String pfad, ObjectNode daten, Map<String, String> zusatz) throws ApplicationException
  {
    try
    {
      URL url = new URL(Kartenzugang.EINSTELLUNGEN.getString("adresse", ADRESSE) + pfad);
      // Die PIN geht nur verschluesselt hinaus, ausser an den eigenen Rechner zum Testen
      if (!"https".equals(url.getProtocol()) && !Set.of("localhost", "127.0.0.1").contains(url.getHost()))
        throw new IOException("Die Adresse muss mit https beginnen");
      HttpURLConnection c = (HttpURLConnection) url.openConnection();
      try
      {
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent", "Hibiscus Haushalt");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Accept-Language", "de-DE");
        c.setRequestProperty("applicationLocale", "de-DE");
        c.setRequestProperty("Content-Type", "application/json");
        if (schluessel != null)
          c.setRequestProperty("accessToken", schluessel);
        zusatz.forEach(c::setRequestProperty);
        if (daten != null)
        {
          c.setRequestMethod("POST");
          c.setDoOutput(true);
          try (OutputStream o = c.getOutputStream())
          {
            o.write(JSON.writeValueAsBytes(daten));
          }
        }
        Antwort a = new Antwort();
        a.status = c.getResponseCode();
        try (InputStream i = a.status < 400 ? c.getInputStream() : c.getErrorStream())
        {
          if (i != null)
            a.inhalt = JSON.readTree(i.readAllBytes());
        }
        catch (JsonProcessingException e)
        {
          // Zum Beispiel eine Wartungsseite. Dann sagt der Status genug
          a.inhalt = MissingNode.getInstance();
        }
        return a;
      }
      finally
      {
        c.disconnect();
      }
    }
    catch (IOException e)
    {
      Logger.error("Haushalt: Zinia nicht erreichbar", e);
      throw new ApplicationException("Zinia ist nicht erreichbar: " + e.getMessage(), e);
    }
  }
}
