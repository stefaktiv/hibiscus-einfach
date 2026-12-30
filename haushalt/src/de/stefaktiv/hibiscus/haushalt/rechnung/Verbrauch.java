/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Tarif;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehlerart;

/**
 * Berechnet Verbrauch und Kosten aus Zaehlerstaenden. Zwischen zwei Ablesungen wird der Verbrauch
 * gleichmaessig auf die Tage verteilt. Ein Stand gilt fuer den Beginn seines Tages. Ausnahme: Am letzten
 * Tag eines Monats gilt er fuer das Monatsende, damit eine Ablesung am 31.12. das Jahr abschliesst.
 */
public class Verbrauch
{
  /** Unter dieser Zahl von Tagen gibt es ohne Vorjahr keine Hochrechnung. */
  static final int MIN_TAGE = 30;

  private final List<Stand> staende;
  private final List<Tarif> tarife;
  private final boolean gas;
  private final boolean einspeisung;
  private final LocalDate erster;
  private final double[] tage; // Verbrauch je Tag ab "erster", NaN = unbekannt

  public Verbrauch(List<Stand> staende, List<Tarif> tarife, Zaehlerart art)
  {
    this.staende = monatsende(staende);
    this.staende.sort(Comparator.comparing((Stand s) -> s.datum).thenComparing(s -> s.wechsel));
    this.tarife = new ArrayList<>(tarife);
    this.tarife.sort(Comparator.comparing((Tarif t) -> t.ab));
    this.gas = art == Zaehlerart.GAS;
    this.einspeisung = art == Zaehlerart.EINSPEISUNG;
    this.erster = this.staende.isEmpty() ? null : this.staende.get(0).datum;
    this.tage = erster == null ? new double[0] : new double[(int) ChronoUnit.DAYS.between(erster, letzter())];
    for (int i = 1; i < this.staende.size(); ++i)
    {
      Stand a = this.staende.get(i - 1);
      Stand b = this.staende.get(i);
      int n = (int) ChronoUnit.DAYS.between(a.datum, b.datum);
      int start = (int) ChronoUnit.DAYS.between(erster, a.datum);
      // Beim Anfangsstand eines neuen Zaehlers ist der Verbrauch davor unbekannt
      double jeTag = b.wechsel || n == 0 ? Double.NaN : (b.stand - a.stand) / n;
      for (int d = 0; d < n; ++d)
        this.tage[start + d] = jeTag;
    }
  }

  private static List<Stand> monatsende(List<Stand> staende)
  {
    Set<LocalDate> tage = new HashSet<>();
    for (Stand s : staende)
      tage.add(s.datum);
    List<Stand> l = new ArrayList<>();
    for (Stand s : staende)
    {
      LocalDate morgen = s.datum.plusDays(1);
      // Wurde auch am Monatsersten abgelesen, bleiben beide Staende, wo sie sind
      l.add(morgen.getDayOfMonth() == 1 && !tage.contains(morgen) ? new Stand(morgen, s.stand, s.wechsel) : s);
    }
    return l;
  }

  public LocalDate erster()
  {
    return erster;
  }

  public LocalDate letzter()
  {
    return staende.isEmpty() ? null : staende.get(staende.size() - 1).datum;
  }

  private double amTag(LocalDate d)
  {
    long i = ChronoUnit.DAYS.between(erster, d);
    return i < 0 || i >= tage.length ? Double.NaN : tage[(int) i];
  }

  /** Preis, der an diesem Tag gilt, oder null. */
  public Tarif tarif(LocalDate d)
  {
    Tarif t = null;
    for (Tarif x : tarife)
      if (!x.ab.isAfter(d))
        t = x;
    return t;
  }

  /** Verbrauch und Kosten der abgelesenen Tage in [von, bis). */
  public Zeitraum messen(LocalDate von, LocalDate bis)
  {
    return rechnen(von, bis, false);
  }

  /** Wie messen(), schaetzt aber die Tage nach der letzten Ablesung. */
  public Zeitraum hochrechnen(LocalDate von, LocalDate bis)
  {
    return rechnen(von, bis, true);
  }

  private Zeitraum rechnen(LocalDate von, LocalDate bis, boolean schaetzen)
  {
    Zeitraum z = new Zeitraum();
    z.von = von;
    z.bis = bis;
    if (erster == null)
      return z;

    double[] summen = new double[2]; // kWh, Kosten
    boolean[] vorhanden = new boolean[2];
    for (LocalDate d = von; d.isBefore(bis); d = d.plusDays(1))
    {
      double v = amTag(d);
      if (Double.isNaN(v))
        continue;
      z.tage++;
      addieren(z, d, v, summen, vorhanden);
    }

    if (schaetzen && letzter().isBefore(bis) && letzter().isAfter(von))
      schaetzen(z, summen, vorhanden);

    z.kwh = gas && vorhanden[0] ? summen[0] : null;
    z.kosten = vorhanden[1] ? summen[1] : null;
    return z;
  }

  private void schaetzen(Zeitraum z, double[] summen, boolean[] vorhanden)
  {
    // Verhaeltnis zum gleichen Abschnitt des Vorjahres
    double jetzt = 0;
    double damals = 0;
    int vergleich = 0;
    double summe = 0;
    int bekannt = 0;
    for (LocalDate d = z.von; d.isBefore(letzter()); d = d.plusDays(1))
    {
      double a = amTag(d);
      if (Double.isNaN(a))
        continue;
      summe += a;
      bekannt++;
      double b = amTag(d.minusYears(1));
      if (Double.isNaN(b))
        continue;
      jetzt += a;
      damals += b;
      vergleich++;
    }
    boolean profil = true;
    for (LocalDate d = letzter(); d.isBefore(z.bis) && profil; d = d.plusDays(1))
      profil = !Double.isNaN(amTag(d.minusYears(1)));

    if (!profil && bekannt < MIN_TAGE)
      return;

    // Bei wenigen Vergleichstagen waere das Verhaeltnis Zufall, dann gilt das Vorjahr unveraendert
    double faktor = vergleich >= MIN_TAGE && damals > 0 ? Math.max(0.5, Math.min(2, jetzt / damals)) : 1;
    z.vorjahr = profil;
    for (LocalDate d = letzter(); d.isBefore(z.bis); d = d.plusDays(1))
    {
      z.geschaetzt++;
      addieren(z, d, profil ? amTag(d.minusYears(1)) * faktor : summe / bekannt, summen, vorhanden);
    }
  }

  private void addieren(Zeitraum z, LocalDate d, double v, double[] summen, boolean[] vorhanden)
  {
    z.verbrauch += v;
    Tarif t = tarif(d);
    double menge = v;
    if (gas)
    {
      if (t == null || t.brennwert <= 0 || t.zustandszahl <= 0)
      {
        z.preiseVollstaendig = false;
        return;
      }
      menge = v * t.brennwert * t.zustandszahl;
      summen[0] += menge;
      vorhanden[0] = true;
    }
    if (t == null || (t.arbeitspreis <= 0 && t.grundpreis <= 0))
    {
      z.preiseVollstaendig = false;
      return;
    }
    // Bei Einspeisung ist die Summe ein Erloes, der Grundpreis (z.B. Zaehlermiete) mindert ihn
    summen[1] += menge * t.arbeitspreis + (einspeisung ? -1 : 1) * t.grundpreis / d.lengthOfYear();
    vorhanden[1] = true;
  }

  /** Alle Monate mit abgelesenen Tagen, neueste zuerst. */
  public List<Zeitraum> monate()
  {
    List<Zeitraum> l = new ArrayList<>();
    if (erster == null)
      return l;
    for (LocalDate m = erster.withDayOfMonth(1); m.isBefore(letzter()); m = m.plusMonths(1))
      l.add(messen(m, m.plusMonths(1)));
    Collections.reverse(l);
    return l;
  }

  /** Alle Abrechnungsjahre, neueste zuerst. Das letzte wird bei Bedarf hochgerechnet. */
  public List<Zeitraum> jahre(int startmonat)
  {
    List<Zeitraum> l = new ArrayList<>();
    if (erster == null)
      return l;
    LocalDate j = LocalDate.of(erster.getYear(), startmonat, 1);
    if (j.isAfter(erster))
      j = j.minusYears(1);
    for (; j.isBefore(letzter()); j = j.plusYears(1))
    {
      // Vor der ersten Ablesung ist nichts bekannt
      LocalDate von = j.isBefore(erster) ? erster : j;
      l.add(hochrechnen(von, j.plusYears(1)));
    }
    Collections.reverse(l);
    return l;
  }

  /** Summe der vereinbarten Abschlaege: einer je Monatserstem in [von, bis). */
  public double abschlaege(LocalDate von, LocalDate bis)
  {
    double summe = 0;
    LocalDate m = von.getDayOfMonth() == 1 ? von : von.withDayOfMonth(1).plusMonths(1);
    for (; m.isBefore(bis); m = m.plusMonths(1))
    {
      Tarif t = tarif(m);
      if (t != null)
        summe += t.abschlag;
    }
    return summe;
  }

  /**
   * Prueft, ob ein neuer oder geaenderter Stand zu den uebrigen passt.
   * @return Fehlertext oder null.
   */
  public static String pruefen(List<Stand> vorhandene, Stand neu)
  {
    Stand davor = null;
    Stand danach = null;
    Comparator<Stand> folge = Comparator.comparing((Stand s) -> s.datum).thenComparing(s -> s.wechsel);
    for (Stand s : vorhandene)
    {
      if (s.id != 0 && s.id == neu.id)
        continue;
      int v = folge.compare(s, neu);
      if (v == 0)
        return "Für diesen Tag gibt es schon einen Stand.";
      if (v < 0 && (davor == null || folge.compare(s, davor) > 0))
        davor = s;
      if (v > 0 && (danach == null || folge.compare(s, danach) < 0))
        danach = s;
    }
    if (neu.stand < 0)
      return "Der Zählerstand darf nicht negativ sein.";
    if (davor != null && !neu.wechsel && neu.stand < davor.stand)
      return "Stand ist niedriger als der vorherige.";
    if (danach != null && !danach.wechsel && neu.stand > danach.stand)
      return "Stand ist höher als der nächste erfasste.";
    return null;
  }

  /** true, wenn der neue Stand einen mehr als fuenffachen Tagesverbrauch ergibt (wohl Tippfehler). */
  public static boolean auffaellig(List<Stand> vorhandene, Stand neu)
  {
    List<Stand> frueher = new ArrayList<>();
    for (Stand s : vorhandene)
      if (s.datum.isBefore(neu.datum) && (s.id == 0 || s.id != neu.id))
        frueher.add(s);
    if (neu.wechsel || frueher.isEmpty())
      return false;
    Verbrauch v = new Verbrauch(frueher, Collections.emptyList(), Zaehlerart.SONSTIGES);
    Zeitraum z = v.messen(v.erster(), v.letzter());
    if (z.tage < MIN_TAGE || z.verbrauch <= 0)
      return false;
    double jeTag = (neu.stand - v.staende.get(v.staende.size() - 1).stand) / Math.max(1, ChronoUnit.DAYS.between(v.letzter(), neu.datum));
    return jeTag > 5 * z.verbrauch / z.tage;
  }
}
