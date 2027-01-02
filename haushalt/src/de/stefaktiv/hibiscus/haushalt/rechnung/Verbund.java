/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.willuhn.util.ApplicationException;

/**
 * Eine Ausgabe, die auf zwei Konten steht: beim Zahlungsdienst, zum Beispiel PayPal, und als Abbuchung auf dem Girokonto.
 * Dazu kommt oft die Einzahlung, mit der sich der Dienst das Geld geholt hat.
 */
public final class Verbund
{
  /** So lange kann die Abbuchung nach der Zahlung kommen. */
  private static final int TAGE = 10;
  private static final Pattern HAENDLER = Pattern.compile("(?is)Ihr\\s+Einkauf\\s+bei\\s*(.*?)\\s*(?=,|\\b(?:EREF|MREF|CRED|IBAN|BIC|ABWA)\\b|$)");
  private static final Pattern ZURUECK = Pattern.compile("(?is).*(erstatt|refund|r.ckbuch|reversal|r.ckzahl).*");
  private static final Pattern EINZUG = Pattern.compile("(?is).*(.berweisung|transfer|bank|deposit|lastschrift|einzug|einzahlung|general credit).*");
  private static final Set<String> ALLGEMEIN = Set.of("paypal", "shop", "store", "online", "europe", "europa", "germany", "deutschland", "payments",
      "payment", "service", "services", "international", "gesellschaft", "handels", "einkauf");

  /** Vorschlag oder gespeicherte Verknuepfung. */
  public static class Paar
  {
    /** Umsatz auf dem Girokonto. */
    public Buchung abbuchung;
    /** Umsaetze beim Zahlungsdienst, zusammen mit demselben Betrag. */
    public final List<Buchung> zahlungen = new ArrayList<>();
    /** Gutschrift beim Zahlungsdienst oder null. */
    public Buchung einzahlung;
    /** true, wenn es kaum eine andere Moeglichkeit gibt. */
    public boolean sicher;
    /** Woran die Zahlung erkannt ist. */
    public String grund = "";
  }

  public final List<Paar> paare = new ArrayList<>();
  /** Abbuchungen des Dienstes, zu denen es keine eindeutige Zahlung gibt. */
  public final List<Buchung> offen = new ArrayList<>();

  /**
   * @param alle Umsaetze aller Konten, der aelteste zuerst.
   * @param dienst Konten bei PayPal.
   * @param giro nur Abbuchungen von diesem Konto oder null fuer alle.
   * @param vergeben schon verknuepft oder vom Benutzer ausgenommen.
   */
  public Verbund(List<Buchung> alle, Set<Integer> dienst, Integer giro, Set<Integer> vergeben)
  {
    Map<Long, List<Buchung>> zahlungen = new HashMap<>();
    Map<Long, List<Buchung>> einzahlungen = new HashMap<>();
    for (Buchung b : alle)
    {
      if (vergeben.contains(b.id))
        continue;
      long cent = WisoAbgleich.cent(b.betrag);
      if (dienst.contains(b.kontoId))
      {
        if (cent < 0 && !b.zweck.startsWith("Automatische Ausgleichsbuchung"))
          zahlungen.computeIfAbsent(-cent, k -> new ArrayList<>()).add(b);
        else if (cent > 0 && einzahlung(b))
          einzahlungen.computeIfAbsent(cent, k -> new ArrayList<>()).add(b);
      }
      else if (cent < 0 && (giro == null || giro == b.kontoId) && vonPaypal(b))
        offen.add(b);
    }
    for (Buchung g : new ArrayList<>(offen))
      for (Buchung p : kandidaten(zahlungen, g))
        if (haendler(g, p))
        {
          dazu(g, p, true, "Händler, Betrag und Datum passen", zahlungen);
          break;
        }
    // Ohne passenden Namen nur, wenn es auf beiden Seiten keine andere Moeglichkeit gibt
    List<Buchung> rest = new ArrayList<>(offen);
    for (Buchung g : rest)
    {
      List<Buchung> l = kandidaten(zahlungen, g);
      if (l.size() == 1 && rest.stream().filter(x -> WisoAbgleich.cent(x.betrag) == WisoAbgleich.cent(g.betrag) && imZeitraum(x, l.get(0))).count() == 1)
      {
        boolean ohne = ohneHaendler(g);
        dazu(g, l.get(0), ohne, ohne ? "Betrag eindeutig, Abbuchung ohne Händler" : "nur Betrag und Datum passen, bitte ansehen", zahlungen);
      }
    }
    // Mehrere gleich hohe Zahlungen an Privatpersonen: in der Reihenfolge, in der sie gezahlt wurden
    for (Buchung g : new ArrayList<>(offen))
    {
      List<Buchung> l = ohneHaendler(g) ? kandidaten(zahlungen, g) : List.of();
      if (!l.isEmpty())
        dazu(g, l.get(0), false, "mehrere gleich hohe Zahlungen, bitte ansehen", zahlungen);
    }
    paare.sort((a, b) -> a.abbuchung.datum.compareTo(b.abbuchung.datum));
    // Erst die taggenauen Treffer, damit keine Zahlung einer anderen die Einzahlung wegnimmt
    for (int tage = 0; tage <= TAGE + 3; ++tage)
      for (Paar x : paare)
        if (x.einzahlung == null)
          x.einzahlung = suchen(einzahlungen, x, tage);
  }

  private void dazu(Buchung g, Buchung p, boolean sicher, String grund, Map<Long, List<Buchung>> zahlungen)
  {
    Paar x = new Paar();
    x.abbuchung = g;
    x.zahlungen.add(p);
    x.sicher = sicher;
    x.grund = grund;
    paare.add(x);
    offen.remove(g);
    zahlungen.get(-WisoAbgleich.cent(p.betrag)).remove(p);
  }

  private static List<Buchung> kandidaten(Map<Long, List<Buchung>> zahlungen, Buchung g)
  {
    List<Buchung> l = new ArrayList<>();
    for (Buchung p : zahlungen.getOrDefault(-WisoAbgleich.cent(g.betrag), List.of()))
      if (imZeitraum(g, p))
        l.add(p);
    // Nennt die Abbuchung niemanden, ist es eher Geld an eine Person als ein Einkauf
    if (l.size() > 1 && ohneHaendler(g) && l.stream().anyMatch(p -> !einkauf(p)))
      l.removeIf(Verbund::einkauf);
    return l;
  }

  /** PayPal nennt die Art "Purchase". Aeltere Umsaetze haben noch das englische Wort. */
  private static boolean einkauf(Buchung p)
  {
    return art(p).equals("Einkauf");
  }

  public static String art(Buchung p)
  {
    String a = p.art == null ? "" : p.art.trim();
    return a.equalsIgnoreCase("Purchase") ? "Einkauf" : a;
  }

  /** Wie oft die Abbuchungen zu einer Art von Zahlung den Haendler nennen. */
  public static class Anteil
  {
    public int jahr;
    public String art;
    public int alle;
    public int haendler;
    public int ohne;
  }

  /** Je Art und Jahr, das neueste zuerst. */
  public static List<Anteil> arten(List<Paar> paare)
  {
    Map<String, Anteil> m = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
    for (Paar x : paare)
      for (Buchung p : x.zahlungen)
      {
        Anteil a = m.computeIfAbsent(p.datum.getYear() + art(p), k -> new Anteil());
        a.jahr = p.datum.getYear();
        a.art = art(p);
        a.alle++;
        if (ohneHaendler(x.abbuchung))
          a.ohne++;
        else if (haendler(x.abbuchung, p))
          a.haendler++;
      }
    return new ArrayList<>(m.values());
  }

  private static boolean imZeitraum(Buchung g, Buchung p)
  {
    long tage = ChronoUnit.DAYS.between(p.datum, g.datum);
    return tage >= -1 && tage <= TAGE;
  }

  /** Lastschrift von PayPal auf einem anderen Konto. */
  private static boolean vonPaypal(Buchung b)
  {
    return Partner.eng(b.name).contains("paypal");
  }

  /** Name aus der Abbuchung oder leer, zum Beispiel bei Geld an Freunde. */
  private static String name(Buchung g)
  {
    Matcher m = HAENDLER.matcher(g.zweck);
    return m.find() ? m.group(1) : "";
  }

  private static boolean ohneHaendler(Buchung g)
  {
    return Partner.kern(name(g)).replace("paypal", "").replace("europe", "").isEmpty();
  }

  private static boolean haendler(Buchung g, Buchung p)
  {
    for (String n : schreibweisen(p.name))
      for (String z : schreibweisen(g.zweck))
        if (wort(n, Partner.eng(z)))
          return true;
    for (String h : schreibweisen(name(g)))
    {
      String a = Partner.kern(h);
      if (a.isEmpty())
        continue;
      for (String n : schreibweisen(p.name))
      {
        String b = Partner.kern(n);
        if (a.equals(b) || (Math.min(a.length(), b.length()) >= 4 && (a.startsWith(b) || b.startsWith(a)) && !ALLGEMEIN.contains(a) && !ALLGEMEIN.contains(b)))
          return true;
      }
      for (String z : schreibweisen(p.name + " " + p.zweck))
        if (wort(h, Partner.eng(z)))
          return true;
    }
    return false;
  }

  /** Banken machen aus "Ö" je nach Haus "Oe" oder "O", aus "ß" "ss" oder "s". */
  private static Set<String> schreibweisen(String s)
  {
    String k = Zeichen.klartext(s);
    String ohne = k.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u').replace('Ä', 'A').replace('Ö', 'O').replace('Ü', 'U');
    return new java.util.LinkedHashSet<>(List.of(k, ohne, k.replace('ß', 's'), ohne.replace('ß', 's')));
  }

  /** true, wenn ein aussagekraeftiges Wort des Namens im Text steht. */
  private static boolean wort(String name, String text)
  {
    for (String w : Partner.worte(name))
      if (w.length() >= 4 && !ALLGEMEIN.contains(w) && text.contains(w))
        return true;
    return false;
  }

  /** Gutschrift, die vom Bankkonto stammt und nicht von einem Haendler oder einer anderen Person. */
  private static boolean einzahlung(Buchung b)
  {
    String art = b.art == null ? "" : b.art;
    if (ZURUECK.matcher(art).matches() || ZURUECK.matcher(b.zweck).matches())
      return false;
    String name = Partner.eng(b.name);
    return name.isEmpty() || name.contains("paypal") || name.contains("bank") || EINZUG.matcher(art).matches() || EINZUG.matcher(b.zweck).matches();
  }

  private static Buchung suchen(Map<Long, List<Buchung>> einzahlungen, Paar x, int abstand)
  {
    Buchung p = x.zahlungen.get(0);
    List<Buchung> l = einzahlungen.getOrDefault(-WisoAbgleich.cent(x.abbuchung.betrag), List.of());
    for (Buchung b : l)
    {
      if (Math.abs(ChronoUnit.DAYS.between(p.datum, b.datum)) != abstand || b.datum.isBefore(p.datum.minusDays(1)) || b.datum.isAfter(x.abbuchung.datum.plusDays(3)))
        continue;
      l.remove(b);
      return b;
    }
    return null;
  }

  /** Verknuepft, was der Benutzer markiert hat. Auch eine Abbuchung fuer mehrere Zahlungen, wie bei einer Kreditkarte. */
  public static Paar vonHand(List<Buchung> l, Set<Integer> dienst) throws ApplicationException
  {
    Map<Integer, List<Buchung>> konten = new HashMap<>();
    List<Buchung> plus = new ArrayList<>();
    for (Buchung b : l)
      if (b.betrag < 0)
        konten.computeIfAbsent(b.kontoId, k -> new ArrayList<>()).add(b);
      else
        plus.add(b);
    if (konten.size() != 2 || plus.size() > 1)
      throw new ApplicationException("Bitte die Abbuchung vom Girokonto und die Zahlung auf dem anderen Konto zusammen markieren.");
    Integer giro = null;
    for (Map.Entry<Integer, List<Buchung>> e : konten.entrySet())
      if (e.getValue().size() == 1 && !dienst.contains(e.getKey()) && (giro == null || e.getValue().get(0).datum.isAfter(konten.get(giro).get(0).datum)))
        giro = e.getKey();
    if (giro == null)
      throw new ApplicationException("Auf dem Girokonto muss es genau eine Abbuchung sein.");
    Paar x = new Paar();
    x.sicher = true;
    x.abbuchung = konten.remove(giro).get(0);
    x.zahlungen.addAll(konten.values().iterator().next());
    long summe = x.zahlungen.stream().mapToLong(b -> WisoAbgleich.cent(b.betrag)).sum();
    if (summe != WisoAbgleich.cent(x.abbuchung.betrag))
      throw new ApplicationException("Die Beträge passen nicht zusammen. Die Zahlungen müssen zusammen so hoch sein wie die Abbuchung.");
    if (!plus.isEmpty())
    {
      x.einzahlung = plus.get(0);
      if (x.einzahlung.kontoId != x.zahlungen.get(0).kontoId || WisoAbgleich.cent(x.einzahlung.betrag) != -summe)
        throw new ApplicationException("Die Gutschrift passt nicht dazu. Sie muss auf dem Konto der Zahlung stehen und genauso hoch sein.");
    }
    return x;
  }

  /**
   * Umsaetze, die nicht zaehlen. Es zaehlt die Abbuchung. Hat nur die Zahlung eine Kategorie, zaehlt die Zahlung.
   *
   * @param mitKategorie IDs der Umsaetze mit eigener Kategorie oder Aufteilung.
   */
  public static Set<Integer> still(Map<Integer, Paar> gespeichert, Set<Integer> mitKategorie)
  {
    Set<Integer> l = new HashSet<>();
    for (Paar x : gespeichert.values())
    {
      if (x.einzahlung != null)
        l.add(x.einzahlung.id);
      if (!mitKategorie.contains(x.abbuchung.id) && x.zahlungen.stream().allMatch(b -> mitKategorie.contains(b.id)))
        l.add(x.abbuchung.id);
      else
        x.zahlungen.forEach(b -> l.add(b.id));
    }
    return l;
  }
}
