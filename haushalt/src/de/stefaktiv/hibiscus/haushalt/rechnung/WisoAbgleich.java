/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;

/**
 * Vergleicht die Buchungen aus WISO mit den Umsaetzen in Hibiscus. Jeder Umsatz in Hibiscus passt
 * hoechstens zu einer Buchung, damit gleiche Zahlungen am selben Tag richtig gezaehlt werden.
 */
public final class WisoAbgleich
{
  /** In QIF steht nur ein Datum, die Bank kennt Buchungstag und Wertstellung. */
  private static final int TAGE = 5;

  public enum Status
  {
    NEU("wird eingefügt"), DA("schon vorhanden"), KATEGORIE("vorhanden und bekommt die Kategorie"), AUFTEILEN(
        "vorhanden und wird aufgeteilt"), UNSICHER("vermutlich vorhanden"), SPAETER(
        "wird nicht eingefügt"), ZUVIEL("nur in WISO, laut Kontostand nicht bei der Bank");

    private final String text;

    Status(String text)
    {
      this.text = text;
    }

    @Override
    public String toString()
    {
      return text;
    }
  }

  public static class Eintrag
  {
    public final Qif.Satz satz;
    public Status status;
    /** Passender Umsatz in Hibiscus. */
    public Buchung umsatz;
    /** Umsaetze in Hibiscus, wenn die Teile schon einzeln eingefuegt sind. */
    List<Buchung> einzeln = List.of();

    Eintrag(Qif.Satz satz)
    {
      this.satz = satz;
    }
  }

  /** Tag, an dem Kontostand und Umsaetze nicht zusammenpassen. */
  public static class Bruch
  {
    public final LocalDate datum;
    /** Letzter Tag davor, an dem der Kontostand noch bekannt ist. */
    public final LocalDate davor;
    public final double differenz;
    /** Buchungen aus WISO, die in diesem Zeitraum eingefuegt werden. */
    public final List<Eintrag> neu = new ArrayList<>();
    /**
     * Umsatz kurz danach, den die Bank im Kontostand vom Tag davor schon beruecksichtigt hat, oder null. Aeltere Staende
     * werden dann ohne diesen Umsatz gerechnet.
     */
    public Buchung vorgezogen;
    /**
     * Buchungen nur aus WISO, mit denen WISO den Stand der Bank erst wieder erreicht. Sie werden eingefuegt. Sonst leer.
     */
    public Set<Eintrag> nachgeholt = Set.of();
    /** Andere Buchungen aus WISO mit demselben Betrag wenige Tage um eine aus {@link #nachgeholt}, die es auch bei der Bank gibt. */
    public final List<Eintrag> doppelt = new ArrayList<>();

    Bruch(LocalDate davor, LocalDate datum, long cent)
    {
      this.davor = davor;
      this.datum = datum;
      this.differenz = cent / 100.0;
    }

    @Override
    public String toString()
    {
      return "Kontostand um den " + datum.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
    }
  }

  /** Eine Buchung in den Tagen um einen Bruch. */
  public static class Zeile
  {
    public LocalDate datum;
    /** Umsatz in Hibiscus oder null. */
    public Buchung bank;
    /** Buchung aus WISO oder null. */
    public Eintrag wiso;
    public long cent;
    /** Kontostand laut Bank nach dem Umsatz. */
    public Long standBank;
    /** Am letzten Umsatz des Tages: Stand, der sich aus den Umsaetzen ergibt, gerechnet vom ersten Tag nach dem Bruch. */
    public Long gerechnet;
    public Long standWiso;
    /** Am letzten Umsatz des Tages: so viel liegt WISO ueber der Bank, oder null. */
    public Long wisoMinusBank;
    /** true, wenn der Betrag genau der Differenz entspricht. */
    public boolean treffer;
  }

  public final List<Eintrag> eintraege = new ArrayList<>();
  public final List<Bruch> brueche = new ArrayList<>();
  /** Kontostand vor dem Tag der ersten Buchung aus WISO. */
  public double anfang;
  /** true, wenn der Kontostand der Bank bekannt ist. */
  public boolean geprueft;
  /** true, wenn Bank und WISO uebereinstimmen und die Staende vor einer Luecke in der Datei aus WISO stammen. */
  public boolean standAusWiso;
  private final Map<LocalDate, Set<Eintrag>> nachgeholt = new HashMap<>();
  private final Map<LocalDate, Long> ende = new HashMap<>();
  /** Summe der Umsaetze und Stand der Bank am Ende des Tages. */
  private final TreeMap<LocalDate, Long> summen = new TreeMap<>();
  private final TreeMap<LocalDate, Long> bankstand = new TreeMap<>();
  private final List<Buchung> umsaetze;
  private final Long wisoAnfang;
  /** Heutiger Stand in Cent, wenn die Staende der einzelnen Umsaetze nur daraus gerechnet sind wie bei PayPal. Sonst null. */
  public final Long endstand;

  /**
   * @param saetze Buchungen aus WISO, die aelteste zuerst.
   * @param umsaetze alle gebuchten Umsaetze des Kontos, sortiert nach Datum und ID.
   * @param bis fehlende Buchungen nur bis zu diesem Tag einfuegen.
   * @param wisoAnfang Kontostand in Cent vor der ersten Buchung laut WISO oder null. Gilt nur, wenn die Bank keinen geliefert hat.
   */
  public WisoAbgleich(List<Qif.Satz> saetze, List<Buchung> umsaetze, LocalDate bis, Long wisoAnfang)
  {
    this(saetze, umsaetze, bis, wisoAnfang, null);
  }

  /** @param endstand siehe {@link #endstand}. Es gibt dann keine Staende der Bank, an denen sich einzelne Tage pruefen lassen. */
  public WisoAbgleich(List<Qif.Satz> saetze, List<Buchung> umsaetze, LocalDate bis, Long wisoAnfang, Long endstand)
  {
    this.umsaetze = umsaetze;
    this.endstand = endstand;
    for (Qif.Satz s : saetze)
      eintraege.add(new Eintrag(s));
    zuordnen();
    for (Eintrag e : eintraege)
    {
      if (e.status == null)
        e.status = e.satz.datum.isAfter(bis) ? Status.SPAETER : Status.NEU;
      else if (e.status == Status.DA && e.umsatz != null && !e.umsatz.kategorieFest && e.satz.teile.isEmpty() && !e.satz.kategorie.isEmpty())
        e.status = Status.KATEGORIE;
      else if (e.status == Status.DA && e.umsatz != null && !e.umsatz.geteilt && !e.satz.teile.isEmpty())
        e.status = Status.AUFTEILEN;
    }
    this.wisoAnfang = wisoAnfang;
    if (endstand == null)
      bankpruefung();
    kontostand(wisoAnfang);
  }

  public long anzahl(Status s)
  {
    return eintraege.stream().filter(e -> e.status == s).count();
  }

  // ---------------------------------------------------------------- Zuordnung

  /** WISO bucht damit einen Unterschied zum gemeldeten Kontostand aus, den keine Buchung erklaert. */
  public static boolean ausgleich(Qif.Satz s)
  {
    return s.zweck.startsWith("Automatische Ausgleichsbuchung");
  }

  /** Transaktionscode von PayPal. WISO schreibt ihn ohne Abstand zwischen Status und Art. */
  public static String code(String zweck)
  {
    Matcher m = CODE.matcher(zweck);
    while (m.find())
      if (m.group().chars().filter(Character::isDigit).count() >= 3 && m.group().chars().anyMatch(Character::isLetter))
        return m.group();
    return null;
  }

  private static final Pattern CODE = Pattern.compile("(?<![0-9A-Z])[0-9A-Z]{17}(?=[A-ZÄÖÜ]?[a-zäöü]|[^0-9A-Za-zÄÖÜäöü]|$)");

  /** Umsaetze im Zeitraum der Datei, zu denen WISO keine Buchung hat. */
  public List<Buchung> nurHibiscus()
  {
    LocalDate von = eintraege.get(0).satz.datum;
    LocalDate bis = eintraege.get(eintraege.size() - 1).satz.datum;
    Set<Buchung> da = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    for (Eintrag e : eintraege)
    {
      da.add(e.umsatz);
      da.addAll(e.einzeln);
    }
    List<Buchung> l = new ArrayList<>();
    for (Buchung b : umsaetze)
      if (!da.contains(b) && !b.datum.isBefore(von) && !b.datum.isAfter(bis))
        l.add(b);
    return l;
  }

  /** Gleicher Transaktionscode. WISO trennt Zahlung und Gebuehr, PayPal bucht beides in einer Summe. */
  private void codes(Map<Long, List<Buchung>> frei)
  {
    Map<String, List<Eintrag>> wiso = new HashMap<>();
    for (Eintrag e : eintraege)
      if (e.satz.code != null)
        wiso.computeIfAbsent(e.satz.code, k -> new ArrayList<>()).add(e);
    if (wiso.isEmpty())
      return;
    Map<String, List<Buchung>> da = new HashMap<>();
    for (Buchung b : umsaetze)
      if (b.code != null && wiso.containsKey(b.code))
        da.computeIfAbsent(b.code, k -> new ArrayList<>()).add(b);
    for (Map.Entry<String, List<Buchung>> x : da.entrySet())
    {
      List<Eintrag> l = wiso.get(x.getKey());
      for (Buchung b : x.getValue())
      {
        List<Eintrag> treffer = new ArrayList<>();
        for (Eintrag e : l)
          if (e.status == null && treffer.isEmpty() && e.satz.cent == cent(b.betrag))
            treffer.add(e);
        if (treffer.isEmpty())
        {
          l.stream().filter(e -> e.status == null).forEach(treffer::add);
          if (treffer.stream().mapToLong(e -> e.satz.cent).sum() != cent(b.betrag))
            continue;
          // Die Zahlung selbst traegt die Kategorie, nicht die Gebuehr
          treffer.sort((p, q) -> Long.compare(Math.abs(q.satz.cent), Math.abs(p.satz.cent)));
        }
        if (treffer.isEmpty())
          continue;
        frei.get(cent(b.betrag)).remove(b);
        treffer.forEach(e -> e.status = Status.DA);
        treffer.get(0).umsatz = b;
      }
    }
  }

  private void zuordnen()
  {
    Map<Long, List<Buchung>> frei = new HashMap<>();
    for (Buchung b : umsaetze)
      frei.computeIfAbsent(cent(b.betrag), k -> new ArrayList<>()).add(b);
    codes(frei);
    // Vom sicheren zum unsicheren Treffer
    for (int stufe = 0; stufe < 4; ++stufe)
    {
      for (Eintrag e : eintraege)
      {
        if (e.status != null)
          continue;
        // Ein Ausgleich darf keiner echten Zahlung den Umsatz wegnehmen
        if (endstand != null && (stufe == 1 || stufe == 2) && ausgleich(e.satz))
          continue;
        Buchung b = suchen(frei, e.satz, stufe);
        if (b != null)
        {
          frei.get(e.satz.cent).remove(b);
          e.umsatz = b;
          e.status = stufe == 3 ? Status.UNSICHER : Status.DA;
        }
      }
      // Aufgeteilte Buchungen aus einem frueheren Import
      if (stufe == 0)
        for (Eintrag e : eintraege)
          if (e.status == null && !e.satz.teile.isEmpty())
            teile(frei, e);
    }
  }

  private static void teile(Map<Long, List<Buchung>> frei, Eintrag e)
  {
    List<Buchung> gefunden = new ArrayList<>();
    for (Qif.Satz t : e.satz.teile)
    {
      Buchung b = suchen(frei, t, 0);
      if (b == null)
        break;
      frei.get(t.cent).remove(b);
      gefunden.add(b);
    }
    if (gefunden.size() == e.satz.teile.size())
    {
      e.status = Status.DA;
      e.einzeln = gefunden;
    }
    else
      for (Buchung b : gefunden)
        frei.get(cent(b.betrag)).add(b);
  }

  /** Alle Buchungen einige Tage vor und nach dem Bruch, die aelteste zuerst. */
  public List<Zeile> umgebung(Bruch b)
  {
    LocalDate anker = bankstand.ceilingKey(b.davor.plusDays(1));
    LocalDate von = b.davor.minusDays(TAGE);
    LocalDate bis = anker.plusDays(TAGE);
    Map<Buchung, Eintrag> paar = new IdentityHashMap<>();
    TreeMap<LocalDate, List<Zeile>> tage = new TreeMap<>();
    for (Eintrag e : eintraege)
    {
      if (e.umsatz != null)
        paar.put(e.umsatz, e);
      for (Buchung x : e.einzeln)
        paar.put(x, e);
    }
    for (Buchung x : umsaetze)
      if (!x.datum.isBefore(von) && !x.datum.isAfter(bis))
      {
        Zeile z = zeile(tage, x.datum, paar.get(x), cent(x.betrag), b);
        z.bank = x;
        z.standBank = cent(x.saldo) == 0 ? null : cent(x.saldo);
      }
    for (Eintrag e : eintraege)
      if (e.umsatz == null && e.einzeln.isEmpty() && !e.satz.datum.isBefore(von) && !e.satz.datum.isAfter(bis))
        zeile(tage, e.satz.datum, e, e.satz.cent, b);
    List<Zeile> l = new ArrayList<>();
    for (Map.Entry<LocalDate, List<Zeile>> t : tage.entrySet())
    {
      long stand = bankstand.get(anker);
      if (t.getKey().isBefore(anker))
        for (long x : summen.subMap(t.getKey(), false, anker, true).values())
          stand -= x;
      else
        for (long x : summen.subMap(anker, false, t.getKey(), true).values())
          stand += x;
      Zeile letzte = t.getValue().get(t.getValue().size() - 1);
      letzte.gerechnet = stand;
      if (wisoAnfang != null && bankstand.containsKey(t.getKey()))
        letzte.wisoMinusBank = wisoStand(t.getKey()) - bankstand.get(t.getKey());
      l.addAll(t.getValue());
    }
    return l;
  }

  /** Kontostand in WISO, wenn alle Buchungen bis zu diesem Buchungstag zaehlen. */
  private long wisoStand(LocalDate tag)
  {
    long stand = wisoAnfang - eintraege.get(0).satz.versatz;
    long versatz = 0;
    for (Eintrag e : eintraege)
    {
      if (e.satz.datum.isAfter(tag))
        break;
      stand += e.satz.cent;
      versatz = e.satz.versatz;
    }
    return stand + versatz;
  }

  private static Zeile zeile(Map<LocalDate, List<Zeile>> tage, LocalDate tag, Eintrag e, long cent, Bruch b)
  {
    Zeile z = new Zeile();
    z.datum = tag;
    z.wiso = e;
    z.cent = cent;
    z.standWiso = e == null ? null : e.satz.stand;
    z.treffer = Math.abs(cent) == Math.abs(cent(b.differenz));
    tage.computeIfAbsent(tag, k -> new ArrayList<>()).add(z);
    return z;
  }

  /**
   * true, wenn der Unterschied nur wenige Tage besteht oder bis zum aeltesten Umsatz der Bank reicht, der kurz davor liegt.
   * Dann kann die Bank einen spaeteren Umsatz dort schon eingerechnet haben.
   */
  private static boolean amRand(List<LocalDate> l, long[] summe, Long[] bekannt, int i, long stand)
  {
    long versatz = stand - bekannt[i];
    long s = stand - summe[i];
    for (int p = i - 1; p >= 0; --p)
    {
      if (bekannt[p] != null)
      {
        if (bekannt[p] + versatz != s)
          return bekannt[p] == s;
        if (l.get(p).isBefore(l.get(i).minusDays(2 * TAGE)))
          return false;
      }
      s -= summe[p];
    }
    return true;
  }

  /** Stufe 0: Tag und Partner, 1: Tag, 2: wenige Tage und Partner, 3: wenige Tage. */
  private static Buchung suchen(Map<Long, List<Buchung>> frei, Qif.Satz s, int stufe)
  {
    Buchung bester = null;
    long abstand = Long.MAX_VALUE;
    for (Buchung b : frei.getOrDefault(s.cent, List.of()))
    {
      long tage = Math.min(tage(s.datum, b.datum), tage(s.valuta == null ? s.datum : s.valuta, b.valuta == null ? b.datum : b.valuta));
      if (s.valuta == null && b.valuta != null)
        tage = Math.min(tage, tage(s.datum, b.valuta));
      if (tage > (stufe < 2 ? 0 : TAGE) || tage >= abstand)
        continue;
      if (stufe % 2 == 0 && !partner(s, b))
        continue;
      bester = b;
      abstand = tage;
    }
    return bester;
  }

  private static boolean partner(Qif.Satz s, Buchung b)
  {
    if (Partner.gleich(s.referenz, b.referenz) || Partner.gleich(s.iban, b.iban) || Partner.namePasst(s.name, b.name))
      return true;
    String x = Partner.eng(s.zweck);
    String y = Partner.eng(b.zweck);
    return x.length() >= 8 && y.length() >= 8 && (x.contains(y) || y.contains(x));
  }

  private static long tage(LocalDate a, LocalDate b)
  {
    return Math.abs(ChronoUnit.DAYS.between(a, b));
  }

  static long cent(double d)
  {
    return Math.round(d * 100);
  }

  // ---------------------------------------------------------------- Kontostand

  /** Nachgereichter Teil des ersten Tages der Bank, den nur WISO kennt. */
  private long ersterTag;

  /**
   * Zwischen zwei Tagen mit Kontostand der Bank ist genau bekannt, wie viel dort fehlt. Was darueber hinausgeht, steht nur
   * in WISO und wird nicht eingefuegt, zum Beispiel eine von Hand doppelt erfasste Buchung.
   */
  private void bankpruefung()
  {
    TreeMap<LocalDate, List<Buchung>> bank = new TreeMap<>();
    for (Buchung b : umsaetze)
      bank.computeIfAbsent(b.datum, k -> new ArrayList<>()).add(b);
    if (bank.size() < 2 || umsaetze.stream().noneMatch(b -> cent(b.saldo) != 0))
      return;
    TreeMap<LocalDate, List<Eintrag>> neu = new TreeMap<>();
    for (Eintrag e : eintraege)
      if (e.status == Status.NEU)
        neu.computeIfAbsent(e.satz.datum, k -> new ArrayList<>()).add(e);
    LocalDate vorher = null;
    for (Map.Entry<LocalDate, List<Buchung>> t : bank.entrySet())
    {
      if (vorher != null)
      {
        List<Eintrag> l = new ArrayList<>();
        neu.subMap(vorher, false, t.getKey(), true).values().forEach(l::addAll);
        long fehlt = tagesende(t.getValue()) - tagesende(bank.get(vorher));
        for (Buchung b : t.getValue())
          fehlt -= cent(b.betrag);
        long summe = l.stream().mapToLong(e -> e.satz.cent).sum();
        boolean passt = fehlt == summe;
        if (!passt && vorher.equals(bank.firstKey()) && neu.containsKey(vorher))
        {
          // Der aelteste Tag der Bank kann unvollstaendig sein. Dann ist sein letzter Stand nicht der vom Tagesende
          List<Eintrag> tag = neu.get(vorher);
          long alle = tag.stream().mapToLong(e -> e.satz.cent).sum();
          if (fehlt - summe == alle || auswahl(tag, fehlt - summe) != null || auswahl(tag, alle - fehlt + summe) != null)
          {
            ersterTag = fehlt - summe;
            passt = true;
          }
        }
        Set<Eintrag> zuviel = passt ? null : auswahl(l, summe - fehlt);
        if (zuviel != null && gleichauf(bank.tailMap(t.getKey(), true)))
          nachgeholt.put(vorher, zuviel);
        else if (zuviel != null)
          for (Eintrag e : zuviel)
            e.status = Status.ZUVIEL;
      }
      vorher = t.getKey();
    }
  }

  /**
   * true, wenn der Stand in WISO an den meisten der ersten Tage mit dem der Bank uebereinstimmt. Dann ist in WISO insgesamt
   * nichts zu viel gebucht. Gerechnet wird nach Buchungstag, weil WISO nach Wertstellung sortieren kann.
   */
  private boolean gleichauf(SortedMap<LocalDate, List<Buchung>> bank)
  {
    if (wisoAnfang == null)
      return false;
    int gleich = 0;
    int tage = 0;
    for (Map.Entry<LocalDate, List<Buchung>> t : bank.entrySet())
    {
      if (++tage > 15)
        break;
      if (wisoStand(t.getKey()) == tagesende(t.getValue()))
        gleich++;
    }
    return gleich * 2 > Math.min(tage, 15);
  }

  /**
   * Eine oder zwei Buchungen mit dieser Summe oder null, wenn es keine oder mehrere Moeglichkeiten gibt. Mehr Buchungen
   * ergaeben zu leicht zufaellig die gesuchte Summe.
   */
  private static Set<Eintrag> auswahl(List<Eintrag> l, long summe)
  {
    for (int paar = 0; paar < 2; ++paar)
    {
      Set<Eintrag> x = null;
      for (int i = 0; i < l.size(); ++i)
        for (int j = paar == 0 ? i : i + 1; j < (paar == 0 ? i + 1 : l.size()); ++j)
        {
          if (l.get(i).satz.cent + (paar == 0 ? 0 : l.get(j).satz.cent) != summe)
            continue;
          if (x != null)
            return null;
          x = new HashSet<>(List.of(l.get(i)));
          x.add(l.get(j));
        }
      if (x != null)
        return x;
    }
    return null;
  }

  /** Kontostand nach dem eingefuegten Umsatz. An gemischten Tagen gilt der Stand am Ende des Tages. */
  public double[] staende(Eintrag e)
  {
    return staende.get(e);
  }

  private final Map<Eintrag, double[]> staende = new HashMap<>();

  private void kontostand(Long wisoAnfang)
  {
    TreeMap<LocalDate, List<Buchung>> alt = new TreeMap<>();
    TreeMap<LocalDate, List<Eintrag>> neu = new TreeMap<>();
    Set<LocalDate> tage = new HashSet<>();
    // Ohne Kontostand der Bank steht in jedem Umsatz 0
    geprueft = endstand != null || umsaetze.stream().anyMatch(b -> cent(b.saldo) != 0);
    for (Buchung b : umsaetze)
      alt.computeIfAbsent(b.datum, k -> new ArrayList<>()).add(b);
    for (Eintrag e : eintraege)
      if (e.status == Status.NEU)
        neu.computeIfAbsent(e.satz.datum, k -> new ArrayList<>()).add(e);
    tage.addAll(alt.keySet());
    tage.addAll(neu.keySet());
    if (tage.isEmpty())
      return;
    List<LocalDate> l = new ArrayList<>(tage);
    l.sort(null);
    long[] summe = new long[l.size()];
    Long[] bekannt = new Long[l.size()];
    int letzter = -1;
    for (int i = 0; i < l.size(); ++i)
    {
      for (Buchung b : alt.getOrDefault(l.get(i), List.of()))
        summe[i] += cent(b.betrag);
      for (Eintrag e : neu.getOrDefault(l.get(i), List.of()))
        summe[i] += e.satz.cent;
      if (endstand != null)
      {
        if (i == l.size() - 1)
        {
          bekannt[i] = endstand;
          letzter = i;
        }
      }
      else if (geprueft && alt.containsKey(l.get(i)))
      {
        bekannt[i] = tagesende(alt.get(l.get(i))) + (l.get(i).equals(alt.firstKey()) ? ersterTag : 0);
        letzter = i;
      }
    }
    for (int i = 0; i < l.size(); ++i)
    {
      summen.put(l.get(i), summe[i]);
      if (bekannt[i] != null)
        bankstand.put(l.get(i), bekannt[i]);
    }
    // Rueckwaerts vom letzten bekannten Stand, danach vorwaerts
    long stand = letzter < 0 ? 0 : bekannt[letzter];
    long versatz = 0;
    for (int i = letzter; i >= 0; --i)
    {
      if (bekannt[i] != null)
      {
        if (bekannt[i] == stand)
          versatz = 0;
        else if (versatz == 0 || bekannt[i] + versatz != stand)
        {
          int naechster = i + 1;
          while (bekannt[naechster] == null)
            ++naechster;
          Bruch b = new Bruch(l.get(i), l.get(naechster), stand - bekannt[i]);
          neu.subMap(l.get(i), true, l.get(naechster), true).values().forEach(b.neu::addAll);
          brueche.add(0, b);
          b.nachgeholt = nachgeholt.getOrDefault(l.get(i), Set.of());
          if (b.nachgeholt.isEmpty() && amRand(l, summe, bekannt, i, stand))
            for (List<Buchung> tag : alt.subMap(l.get(naechster), true, l.get(naechster).plusDays(TAGE), true).values())
              for (Buchung u : tag)
                if (b.vorgezogen == null && cent(u.betrag) == bekannt[i] - stand)
                  b.vorgezogen = u;
          for (Eintrag n : b.nachgeholt)
            for (Eintrag e : eintraege)
              if (e.umsatz != null && e.satz.cent == n.satz.cent && tage(e.satz.datum, n.satz.datum) <= TAGE && !b.doppelt.contains(e))
                b.doppelt.add(e);
          boolean geklaert = b.vorgezogen != null || !b.nachgeholt.isEmpty();
          versatz = geklaert ? stand - bekannt[i] : 0;
          if (!geklaert)
            stand = bekannt[i];
        }
      }
      ende.put(l.get(i), stand);
      stand -= summe[i];
    }
    long vorher = stand;
    stand = letzter < 0 ? 0 : bekannt[letzter];
    for (int i = letzter + 1; i < l.size(); ++i)
    {
      stand += summe[i];
      ende.put(l.get(i), stand);
    }
    // Stand vor dem ersten Tag aus WISO. In Hibiscus kann es noch aeltere Umsaetze geben.
    for (int i = 0; i < l.size() && l.get(i).isBefore(eintraege.get(0).satz.datum); ++i)
      vorher = ende.get(l.get(i));
    if (!geprueft && wisoAnfang != null)
    {
      long plus = wisoAnfang - vorher;
      ende.replaceAll((tag, x) -> x + plus);
      vorher = wisoAnfang;
    }
    long luecke = eintraege.get(0).satz.versatz;
    if (geprueft && wisoAnfang != null && luecke != 0 && vorher + luecke == wisoAnfang)
    {
      standAusWiso = true;
      vorher = wisoAnfang;
    }
    anfang = vorher / 100.0;
    for (Map.Entry<LocalDate, List<Eintrag>> t : neu.entrySet())
    {
      long s = ende.get(t.getKey());
      boolean gemischt = alt.containsKey(t.getKey());
      if (!gemischt)
        for (Eintrag e : t.getValue())
          s -= e.satz.cent;
      for (Eintrag e : t.getValue())
      {
        List<Qif.Satz> teile = e.satz.einzeln();
        double[] d = new double[teile.size()];
        for (int i = 0; i < d.length; ++i)
        {
          if (!gemischt)
            s += teile.get(i).cent;
          d[i] = (standAusWiso ? s + e.satz.versatz : s) / 100.0;
        }
        staende.put(e, d);
      }
    }
  }

  /** Manche Banken liefern die neueste Buchung des Tages zuerst. */
  private static long tagesende(List<Buchung> l)
  {
    // Der Stand am Ende ist der einzige, von dem kein anderer Umsatz des Tages ausgeht, egal in welcher Reihenfolge sie liegen
    Map<Long, Integer> offen = new HashMap<>();
    for (Buchung b : l)
    {
      offen.merge(cent(b.saldo), 1, Integer::sum);
      offen.merge(cent(b.saldo) - cent(b.betrag), -1, Integer::sum);
    }
    offen.values().removeIf(n -> n <= 0);
    if (offen.size() == 1)
      return offen.keySet().iterator().next();
    int auf = 0, ab = 0;
    for (int i = 1; i < l.size(); ++i)
    {
      Buchung a = l.get(i - 1);
      Buchung b = l.get(i);
      if (cent(b.saldo) - cent(b.betrag) == cent(a.saldo))
        auf++;
      if (cent(a.saldo) - cent(a.betrag) == cent(b.saldo))
        ab++;
    }
    return cent(l.get(ab > auf ? 0 : l.size() - 1).saldo);
  }

  /** Buchungen, bei denen Buchungsdatum und Wertstellung mehr als einen Monat auseinanderliegen, meist ein Tippfehler. */
  public List<Qif.Satz> weitAuseinander()
  {
    List<Qif.Satz> l = new ArrayList<>();
    for (Eintrag e : eintraege)
      if (e.satz.valuta != null && Math.abs(java.time.temporal.ChronoUnit.DAYS.between(e.satz.valuta, e.satz.datum)) > 31)
        l.add(e.satz);
    return l;
  }
}
