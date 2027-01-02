/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import de.stefaktiv.hibiscus.haushalt.karte.Antworten;
import de.stefaktiv.hibiscus.haushalt.karte.Karte;
import de.stefaktiv.hibiscus.haushalt.karte.Kartenabgleich;
import de.stefaktiv.hibiscus.haushalt.karte.Kartenabgleich.Vorhanden;
import de.stefaktiv.hibiscus.haushalt.karte.Kartenumsatz;

/** Antworten von Zinia lesen und abgleichen, ohne Netzwerk. Alle Daten sind erfunden. */
public class KartenTest
{
  static int n;
  static final ObjectMapper JSON = new ObjectMapper();

  static void gleich(String was, Object soll, Object ist)
  {
    if (!String.valueOf(soll).equals(String.valueOf(ist)))
      throw new AssertionError(was + ": erwartet " + soll + ", bekommen " + ist);
    n++;
  }

  static Kartenumsatz lesen(String json) throws Exception
  {
    return Antworten.umsatz(JSON.readTree(json.replace('\'', '"')));
  }

  static LocalDate t(int tag)
  {
    return LocalDate.of(2026, 5, tag);
  }

  static Kartenumsatz u(String id, int tag, int valuta, long cent, boolean vorgemerkt)
  {
    return new Kartenumsatz(id, t(tag), t(valuta), cent, cent > 0, vorgemerkt, "Laden", "", "");
  }

  public static void main(String[] x) throws Exception
  {
    java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Berlin"));
    List<Karte> k = Antworten.karten(JSON.readTree("{\"elements\":[{\"id\":\"K1\",\"last4DigitsPan\":\"1234\",\"creditDetails\":{\"currentBalance\":210.35}}]}"));
    gleich("Schulden sind negativ", "1234 -21035", k.get(0).endziffern + " " + k.get(0).stand);
    try
    {
      Antworten.karten(JSON.readTree("{\"elements\":[{\"id\":\"K1\",\"last4DigitsPan\":\"1234\"}]}"));
      throw new AssertionError("Karte ohne Stand angenommen");
    }
    catch (de.willuhn.util.ApplicationException e)
    {
      gleich("Karte ohne Stand", true, e.getMessage().contains("anders als erwartet"));
    }

    Kartenumsatz a = lesen("{'id':'A','dateTime':'2026-05-03T22:30:00Z','settlementDate':'2026-05-05','transactionTypeCode':'D','transactionStatusCode':'SETTLED',"
        + "'description':'US SHOP NEW YORK','merchantDetails':{'name':'US Shop'},'amounts':[{'currency':'USD','totalAmount':-11.5},{'currency':'EUR','totalAmount':-10.07}]}");
    gleich("Tag in Berlin", t(4), a.datum);
    gleich("Wertstellung", t(5), a.valuta);
    gleich("Betrag in Euro", -1007L, a.cent);
    gleich("Zweck", "US SHOP NEW YORK, 11,50 USD", a.zweck());
    gleich("Art", "Kartenzahlung", a.art());
    Kartenumsatz b = lesen("{'id':'B','dateTime':'2026-05-03','settlementDate':null,'transactionTypeCode':'C','transactionStatusCode':'AUTHORIZED',"
        + "'description':null,'merchantDetails':null,'amounts':[{'currency':'EUR','totalAmount':'5'}]}");
    gleich("ohne Haendler und Text", "Gutschrift 500 true 2026-05-03", b.zweck() + " " + b.cent + " " + b.vorgemerkt + " " + b.valuta);
    gleich("nur Punkte", null, lesen("{'id':'P','dateTime':'2026-05-03','amounts':[]}"));

    // Zinia liefert das Neueste zuerst
    List<Kartenumsatz> l = new ArrayList<>(List.of(u("5", 20, 20, -500, true), u("4", 19, 20, -400, false), u("3", 18, 19, -300, false),
        u("2", 10, 12, -1000, false), u("1", 10, 11, -1000, false)));
    List<Vorhanden> da = new ArrayList<>();
    Kartenabgleich g = new Kartenabgleich(l, da, t(1));
    gleich("erster Abruf", "[1, 2, 3, 4, 5]", g.neu.stream().map(q -> q.id).toList());
    gleich("Summe ohne Vorgemerkte", -2700L, g.summe());

    Vorhanden gebucht = new Vorhanden(t(18), t(18), -300, "3", true);
    Vorhanden weg = new Vorhanden(t(17), t(17), -700, "9", true);
    Vorhanden frueher = new Vorhanden(LocalDate.of(2026, 4, 20), null, -800, "8", true);
    Collections.addAll(da, gebucht, weg, frueher, new Vorhanden(t(12), null, -1000, null, false), new Vorhanden(t(20), t(20), -400, "4", false));
    g = new Kartenabgleich(l, da, t(1));
    gleich("WISO-Umsatz passt zu genau einem", "[1, 5]", g.neu.stream().map(q -> q.id).toList());
    gleich("Vormerkung wird gebucht", "3", g.aendern.get(gebucht).id);
    gleich("Vormerkung entfaellt", true, g.weg.size() == 1 && g.weg.get(0) == weg);
    gleich("Summe mit gebuchter Vormerkung", -1300L, g.summe());
    gleich("unveraenderte Liste", "[]", new Kartenabgleich(l, l.stream().map(q -> new Vorhanden(q.datum, q.valuta, q.cent, q.id, q.vorgemerkt)).toList(), t(1)).neu);
    System.out.println("KartenTest: " + n + " Pruefungen bestanden");
  }
}
