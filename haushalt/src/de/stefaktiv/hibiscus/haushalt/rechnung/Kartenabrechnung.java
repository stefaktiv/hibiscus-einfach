/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;
import de.willuhn.util.ApplicationException;

/**
 * Sammelabbuchungen einer Kreditkarte und die Umsaetze, aus denen sie bestehen. Die Bank nennt den Abrechnungszeitraum nicht. Er
 * ergibt sich daraus, dass die Umsaetze zusammen auf den Cent so hoch sind wie die Abbuchung und dass jeder Zeitraum dort
 * anfaengt, wo der vorige aufhoert.
 */
public final class Kartenabrechnung
{
  /** So weit liegen Abbuchung und Gutschrift auf der Karte hoechstens auseinander. */
  private static final int GUTSCHRIFT = 10;
  /** So lange nach dem letzten Umsatz kann die Abbuchung kommen. */
  private static final int EINZUG = 45;
  /** Am Ende des Zeitraums rutscht manchmal eine Buchung in die andere Abrechnung. */
  private static final int RAND = 5;
  private static final Pattern BANK = Pattern.compile("zinia|openbank|amazonvisa|kreditkarte|creditcard");

  /** Abbuchung, deren Umsaetze sich nicht bestimmen lassen. */
  public static class Offen
  {
    public Buchung abbuchung;
    public String grund;
  }

  /** Neue Verknuepfungen, die aelteste zuerst. */
  public final List<Paar> paare = new ArrayList<>();
  public final List<Offen> offen = new ArrayList<>();

  private static class Abrechnung
  {
    Buchung giro;
    Buchung gutschrift;
    List<Buchung> umsaetze;
    /** Der Anfang des Zeitraums ist nur aus dieser einen Abrechnung geraten. */
    boolean geraten;
  }

  /** Wo ein Zeitraum aufhoert. */
  private static class Grenze
  {
    LocalDate bis;
    /** Liegt vor der Grenze, gehoert aber in den naechsten Zeitraum. */
    List<Buchung> spaeter = List.of();
    /** Liegt nach der Grenze und ist schon abgerechnet. */
    Buchung frueher;
    List<Buchung> umsaetze;
  }

  private final Function<Buchung, LocalDate> tag;
  private final List<Buchung> umsaetze;
  private final List<Abrechnung> abrechnungen;

  private Kartenabrechnung(Function<Buchung, LocalDate> tag, List<Buchung> umsaetze, List<Abrechnung> abrechnungen)
  {
    this.tag = tag;
    this.umsaetze = new ArrayList<>(umsaetze);
    this.umsaetze.sort(Comparator.comparing(tag));
    this.abrechnungen = abrechnungen;
  }

  /**
   * @param alle Umsaetze aller Konten, der aelteste zuerst.
   * @param karte Konto der Kreditkarte.
   * @param giro Konto, von dem abgebucht wird.
   * @param erledigt schon verknuepft oder vom Benutzer ausgenommen.
   * @param gespeichert schon verknuepfte Abrechnungen.
   * @param kategorien IDs der Kategorien fuer Kreditkartenabrechnungen.
   * @param geteilt Umsaetze, die schon von Hand aufgeteilt sind.
   */
  public Kartenabrechnung(List<Buchung> alle, int karte, int giro, Set<Integer> erledigt, Map<Integer, Paar> gespeichert, Set<String> kategorien, Set<Integer> geteilt)
  {
    this(Kartenabrechnung::valuta, List.of(), List.of());
    List<Buchung> aufKarte = new ArrayList<>();
    List<Buchung> abbuchungen = new ArrayList<>();
    for (Buchung b : alle)
      if (b.kontoId == karte)
        aufKarte.add(b);
      else if (b.kontoId == giro && b.betrag < 0)
        abbuchungen.add(b);
    if (aufKarte.isEmpty())
      return;
    LocalDate anfang = aufKarte.stream().map(b -> b.datum).min(Comparator.naturalOrder()).get();
    abbuchungen.removeIf(b -> b.datum.isBefore(anfang));

    // Wer so heisst wie eine Kartenabrechnung oder mehrmals eine passende Gutschrift hat, ist die Bank der Karte
    Map<String, Integer> treffer = new HashMap<>();
    for (Buchung g : abbuchungen)
      if (gutschrift(g, aufKarte, Set.of()) != null)
        treffer.merge(partner(g), 1, Integer::sum);
    List<Abrechnung> l = new ArrayList<>();
    Set<Integer> vergeben = new HashSet<>();
    Set<Integer> bekannt = new HashSet<>();
    for (Buchung g : abbuchungen)
      if (BANK.matcher(Partner.eng(g.name + g.zweck)).find() || g.kategorieId != null && kategorien.contains(g.kategorieId))
        bekannt.add(g.id);
    for (Buchung g : abbuchungen)
    {
      if (bekannt.isEmpty() ? treffer.getOrDefault(partner(g), 0) < 2 : !bekannt.contains(g.id))
        continue;
      Abrechnung a = new Abrechnung();
      a.giro = g;
      a.gutschrift = gutschrift(g, aufKarte, vergeben);
      if (a.gutschrift != null)
        vergeben.add(a.gutschrift.id);
      l.add(a);
    }
    aufKarte.removeIf(b -> vergeben.contains(b.id));

    // Banken rechnen nach dem Buchungstag ab. Nennt die Karte ihn anders, hilft der Kauftag
    List<Abrechnung> beste = rechnen(Kartenabrechnung::valuta, aufKarte, l);
    List<Abrechnung> andere = rechnen(b -> b.datum, aufKarte, l);
    if (anzahl(andere) > anzahl(beste))
      beste = andere;

    for (Abrechnung a : beste)
    {
      if (erledigt.contains(a.giro.id))
      {
        // Die Gutschrift auf der Karte kann spaeter kommen als die Abbuchung
        Paar da = gespeichert.get(a.giro.id);
        if (da != null && da.einzahlung == null && a.gutschrift != null && !erledigt.contains(a.gutschrift.id))
        {
          Paar x = new Paar();
          x.abbuchung = da.abbuchung;
          x.zahlungen.addAll(da.zahlungen);
          x.einzahlung = a.gutschrift;
          x.sicher = true;
          x.grund = "schon verknüpft, die Gutschrift auf der Karte kommt dazu";
          paare.add(x);
        }
        continue;
      }
      if (a.umsaetze == null)
      {
        Offen o = new Offen();
        o.abbuchung = a.giro;
        o.grund = ChronoUnit.DAYS.between(anfang, a.giro.datum) < 80 ? "ältere Kartenumsätze fehlen, bitte „Umsätze ab“ früher einstellen"
            : "die Kartenumsätze ergeben nicht genau diesen Betrag";
        offen.add(o);
        continue;
      }
      if (a.umsaetze.stream().anyMatch(b -> erledigt.contains(b.id)) || a.gutschrift != null && erledigt.contains(a.gutschrift.id))
      {
        Offen o = new Offen();
        o.abbuchung = a.giro;
        o.grund = "ein Teil der Umsätze gehört schon zu einer anderen Abrechnung";
        offen.add(o);
        continue;
      }
      Paar x = new Paar();
      x.abbuchung = a.giro;
      x.einzahlung = a.gutschrift;
      x.zahlungen.addAll(a.umsaetze);
      x.sicher = !a.geraten && !geteilt.contains(a.giro.id);
      x.grund = geteilt.contains(a.giro.id) ? "Summe passt, Abbuchung ist schon aufgeteilt, bitte ansehen"
          : a.geraten ? "Summe passt, Zeitraum geschätzt, bitte ansehen" : "Summe passt genau";
      paare.add(x);
    }
  }

  private static LocalDate valuta(Buchung b)
  {
    return b.valuta == null ? b.datum : b.valuta;
  }

  private static String partner(Buchung b)
  {
    return b.glaeubiger == null || b.glaeubiger.isBlank() ? Partner.eng(b.name) : Partner.eng(b.glaeubiger);
  }

  private static Buchung gutschrift(Buchung g, List<Buchung> karte, Set<Integer> vergeben)
  {
    Buchung beste = null;
    for (Buchung b : karte)
      if (WisoAbgleich.cent(b.betrag) == -WisoAbgleich.cent(g.betrag) && !vergeben.contains(b.id) && abstand(b, g) <= GUTSCHRIFT
          && (beste == null || abstand(b, g) < abstand(beste, g)))
        beste = b;
    return beste;
  }

  private static long abstand(Buchung a, Buchung b)
  {
    return Math.abs(ChronoUnit.DAYS.between(a.datum, b.datum));
  }

  private static long anzahl(List<Abrechnung> l)
  {
    return l.stream().filter(a -> a.umsaetze != null).count();
  }

  private static List<Abrechnung> rechnen(Function<Buchung, LocalDate> tag, List<Buchung> umsaetze, List<Abrechnung> vorlage)
  {
    List<Abrechnung> l = new ArrayList<>();
    for (Abrechnung a : vorlage)
    {
      Abrechnung k = new Abrechnung();
      k.giro = a.giro;
      k.gutschrift = a.gutschrift;
      l.add(k);
    }
    new Kartenabrechnung(tag, umsaetze, l).rechnen();
    return l;
  }

  private void rechnen()
  {
    if (umsaetze.isEmpty())
      return;
    LocalDate vorher = tag.apply(umsaetze.get(0)).minusDays(1);
    boolean luecke = false;
    for (int nr = 0; nr < abrechnungen.size();)
    {
      // Wo der Zeitraum anfaengt, zeigt sich daran, dass auch die folgenden Abrechnungen aufgehen
      List<Grenze> beste = List.of();
      boolean geraten = false;
      LocalDate tief = abrechnungen.get(nr).giro.datum.minusDays(EINZUG + 35);
      for (LocalDate t = vorher; t.isBefore(abrechnungen.get(nr).giro.datum); t = t.equals(vorher) && t.isBefore(tief) ? tief : t.plusDays(1))
      {
        Grenze g = new Grenze();
        g.bis = t;
        List<Grenze> l = kette(nr, g);
        if (treffer(l) > treffer(beste))
        {
          beste = l;
          geraten = (luecke || !t.equals(vorher)) && treffer(l) == 1;
        }
      }
      if (beste.isEmpty())
      {
        luecke |= abrechnungen.get(nr++).gutschrift != null;
        continue;
      }
      luecke = false;
      for (Grenze g : beste)
      {
        Abrechnung a = abrechnungen.get(nr++);
        if (g == null)
          continue;
        a.umsaetze = g.umsaetze;
        a.geraten = geraten;
        vorher = g.bis;
      }
    }
  }

  private static long treffer(List<Grenze> l)
  {
    return l.stream().filter(g -> g != null).count();
  }

  /** Die Abrechnungen ab dieser, die nacheinander aufgehen. null steht fuer eine fremde Abbuchung, die nicht zur Karte gehoert. */
  private List<Grenze> kette(int nr, Grenze start)
  {
    List<Grenze> l = new ArrayList<>();
    Grenze g = start;
    for (int i = nr; i < abrechnungen.size(); i++)
    {
      Grenze n = weiter(abrechnungen.get(i).giro, g, !l.isEmpty());
      if (n == null && (l.isEmpty() || abrechnungen.get(i).gutschrift != null))
        break;
      l.add(n);
      if (n != null)
        g = n;
    }
    while (!l.isEmpty() && l.get(l.size() - 1) == null)
      l.remove(l.size() - 1);
    return l;
  }

  /** @param rand true, wenn am Ende des Zeitraums eine Buchung in die andere Abrechnung gehoeren darf. */
  private Grenze weiter(Buchung giro, Grenze g, boolean rand)
  {
    long soll = WisoAbgleich.cent(giro.betrag);
    LocalDate frueh = giro.datum.minusDays(EINZUG);
    if (!frueh.isAfter(g.bis))
      frueh = g.bis.plusDays(1);
    List<LocalDate> enden = new ArrayList<>();
    for (LocalDate t = frueh; !t.isAfter(giro.datum); t = t.plusDays(1))
      enden.add(t);
    // Abgerechnet wird jeden Monat ungefaehr am selben Tag
    LocalDate ziel = rand ? g.bis.plusMonths(1) : giro.datum.minusDays(EINZUG / 3);
    enden.sort(Comparator.comparingLong(t -> Math.abs(ChronoUnit.DAYS.between(t, ziel))));
    for (LocalDate bis : enden)
    {
      List<Buchung> l = zeitraum(g, bis);
      if (!l.isEmpty() && summe(l) == soll)
      {
        Grenze n = new Grenze();
        n.bis = bis;
        n.umsaetze = l;
        return n;
      }
    }
    if (!rand)
      return null;
    for (LocalDate bis : enden)
    {
      if (Math.abs(ChronoUnit.DAYS.between(bis, ziel)) > RAND)
        break;
      List<Buchung> l = zeitraum(g, bis);
      long fehlt = soll - summe(l);
      for (Buchung b : umsaetze)
      {
        long tage = ChronoUnit.DAYS.between(bis, tag.apply(b));
        boolean drin = l.contains(b);
        if (Math.abs(tage) > RAND || b == g.frueher || WisoAbgleich.cent(b.betrag) != (drin ? -fehlt : fehlt) || !drin && tage <= 0 || tag.apply(b).isAfter(giro.datum))
          continue;
        Grenze n = new Grenze();
        n.bis = bis;
        n.umsaetze = l;
        if (drin)
        {
          l.remove(b);
          n.spaeter = List.of(b);
        }
        else
        {
          l.add(b);
          n.frueher = b;
        }
        if (!l.isEmpty())
          return n;
        break;
      }
    }
    return null;
  }

  private List<Buchung> zeitraum(Grenze g, LocalDate bis)
  {
    List<Buchung> l = new ArrayList<>(g.spaeter);
    for (Buchung b : umsaetze)
      if (b != g.frueher && tag.apply(b).isAfter(g.bis) && !tag.apply(b).isAfter(bis))
        l.add(b);
    return l;
  }

  private static long summe(List<Buchung> l)
  {
    return l.stream().mapToLong(b -> WisoAbgleich.cent(b.betrag)).sum();
  }

  /** Verknuepft, was der Benutzer markiert hat: die Abbuchung, die Umsaetze der Karte und, wenn es sie gibt, die Gutschrift der Zahlung. */
  public static Paar vonHand(List<Buchung> l, Set<Integer> karten) throws ApplicationException
  {
    Paar x = new Paar();
    for (Buchung b : l)
      if (karten.contains(b.kontoId))
        x.zahlungen.add(b);
      else if (x.abbuchung == null && b.betrag < 0)
        x.abbuchung = b;
      else
        throw new ApplicationException("Bitte genau eine Abbuchung vom Girokonto und die Umsätze der Karte zusammen markieren.");
    if (x.abbuchung == null || x.zahlungen.stream().map(b -> b.kontoId).distinct().count() != 1)
      throw new ApplicationException("Bitte die Abbuchung vom Girokonto und die Umsätze einer Karte zusammen markieren.");
    long soll = WisoAbgleich.cent(x.abbuchung.betrag);
    if (summe(x.zahlungen) != soll)
    {
      x.einzahlung = x.zahlungen.stream().filter(b -> WisoAbgleich.cent(b.betrag) == -soll).findFirst().orElse(null);
      x.zahlungen.remove(x.einzahlung);
    }
    if (x.zahlungen.isEmpty() || summe(x.zahlungen) != soll)
      throw new ApplicationException("Die Umsätze der Karte müssen zusammen genau so hoch sein wie die Abbuchung.");
    x.sicher = true;
    return x;
  }

  /** Umsaetze, die nicht zaehlen. Anders als bei PayPal zaehlen immer die einzelnen Umsaetze mit ihrer Kategorie. */
  public static Set<Integer> still(Map<Integer, Paar> gespeichert)
  {
    Set<Integer> l = new HashSet<>();
    for (Paar x : gespeichert.values())
    {
      l.add(x.abbuchung.id);
      if (x.einzahlung != null)
        l.add(x.einzahlung.id);
    }
    return l;
  }
}
