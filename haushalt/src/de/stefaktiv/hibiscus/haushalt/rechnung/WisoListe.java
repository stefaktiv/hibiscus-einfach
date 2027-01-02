/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.willuhn.util.ApplicationException;

/** Liest die Buchungsliste, die WISO Mein Geld als Excel- oder CSV-Datei exportiert. */
public final class WisoListe
{
  /** Buchungen eines Kontos, die aelteste zuerst. */
  public static class Konto
  {
    public final List<Qif.Satz> saetze = new ArrayList<>();
    /** Kontostand in Cent vor der ersten Buchung laut Spalte "Stand" oder null, wenn er nicht aufgeht. */
    public Long anfang;
    /** true, wenn die Spalte "Stand" gefuellt ist, aber nicht zu den Buchungen passt. */
    public boolean standPasstNicht;
    /** Stellen, an denen sich der Stand aendert, ohne dass eine Buchung in der Datei steht. */
    public final List<Sprung> spruenge = new ArrayList<>();
    private final List<Roh> zeilen = new ArrayList<>();
  }

  /** Aenderung des Kontostands ohne Buchung zwischen zwei Tagen. */
  public static class Sprung
  {
    public final LocalDate von;
    public final LocalDate bis;
    public final long cent;

    /** Buchungen davor und danach in der Reihenfolge aus WISO. */
    public final List<Qif.Satz> umgebung = new ArrayList<>();

    Sprung(LocalDate von, LocalDate bis, long cent)
    {
      this.von = von;
      this.bis = bis;
      this.cent = cent;
    }

    @Override
    public String toString()
    {
      return "Lücke in WISO um den " + bis.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"));
    }
  }

  /** So viele Zeilen hintereinander muss ein Unterschied bestehen, hoechstens 30. */
  private static int bleibt(int zeilen)
  {
    return Math.min(Math.max(5, Math.min(30, zeilen / 4)), zeilen);
  }

  private static class Roh
  {
    int zeile;
    String id;
    Long stand;
    Qif.Satz satz;

    /** WISO gibt der Gesamtbuchung die Kategorie "Splitbuchung", danach folgen die Teile. */
    boolean geteilt()
    {
      return satz.kategorie.size() == 1 && satz.kategorie.get(0).matches("(?i)split+buchung(en)?");
    }
  }

  private static final String[] PFLICHT = { "BuchungID", "Buchungsdatum", "Wertstellung", "Empfänger/Auftraggeber", "Verwendungszweck",
      "Kategorie", "Kategorie (lang)", "Betrag" };

  private WisoListe()
  {
  }

  /** @return je Konto in WISO die Buchungen. */
  public static Map<String, Konto> lesen(byte[] datei, Pfade pfade) throws ApplicationException
  {
    pfade.unklar.clear();
    List<Map<Integer, String>> zeilen;
    try
    {
      zeilen = Wiso.istExcel(datei) ? Tabelle.excel(datei) : Tabelle.csv(Csv.text(datei));
    }
    catch (Exception e)
    {
      throw new ApplicationException("Die Datei konnte nicht gelesen werden: " + e.getMessage(), e);
    }
    Map<String, Integer> kopf = null;
    Map<String, Konto> l = new LinkedHashMap<>();
    for (int i = 0; i < zeilen.size(); ++i)
    {
      Map<Integer, String> z = zeilen.get(i);
      if (z.isEmpty())
        continue;
      if (kopf == null)
      {
        if (z.containsValue("Betrag") && (z.containsValue("Wertstellung") || z.containsValue("Buchungsdatum")))
          kopf = kopf(z);
        else if (i > 20)
          break;
        continue;
      }
      Roh r = zeile(z, kopf, i + 1, pfade);
      l.computeIfAbsent(feld(z, kopf, "Kontoname").replaceAll("\\s+", " "), k -> new Konto()).zeilen.add(r);
    }
    if (kopf == null)
      throw new ApplicationException("Das ist keine Buchungsliste aus WISO. Die Spalten „Betrag“ und „Wertstellung“ fehlen.");
    if (l.isEmpty())
      throw new ApplicationException("Die Datei enthält keine Buchungen.");
    if (!pfade.unklar.isEmpty())
      throw new ApplicationException("Bei " + pfade.unklar.size() + " Kategorien ist nicht eindeutig, wo eine Ebene endet, zum Beispiel „"
          + pfade.unklar.iterator().next() + "“. Bitte zusätzlich den Kategorienbaum aus WISO auswählen (Datei mit der Endung .Tre).");
    for (Konto k : l.values())
      fertig(k);
    return l;
  }

  private static Map<String, Integer> kopf(Map<Integer, String> z) throws ApplicationException
  {
    Map<String, Integer> kopf = new HashMap<>();
    for (Map.Entry<Integer, String> e : z.entrySet())
      kopf.putIfAbsent(e.getValue(), e.getKey());
    List<String> fehlt = new ArrayList<>();
    for (String s : PFLICHT)
      if (!kopf.containsKey(s))
        fehlt.add(s);
    if (!fehlt.isEmpty())
      throw new ApplicationException("In der Datei fehlen Spalten: " + String.join(", ", fehlt)
          + ". Bitte in WISO unter „Ansicht > Buchungsliste anpassen“ einblenden und noch einmal exportieren.");
    return kopf;
  }

  private static String feld(Map<Integer, String> z, Map<String, Integer> kopf, String name)
  {
    Integer i = kopf.get(name);
    return i == null || z.get(i) == null ? "" : Zeichen.ohneEmoji(z.get(i)).trim();
  }

  private static Roh zeile(Map<Integer, String> z, Map<String, Integer> kopf, int nr, Pfade pfade) throws ApplicationException
  {
    Roh r = new Roh();
    r.zeile = nr;
    r.id = feld(z, kopf, "BuchungID");
    Qif.Satz s = r.satz = new Qif.Satz();
    s.valuta = Tabelle.datum(feld(z, kopf, "Wertstellung"));
    s.datum = Tabelle.datum(feld(z, kopf, "Buchungsdatum"));
    if (s.datum == null)
      s.datum = s.valuta;
    if (s.valuta == null)
      s.valuta = s.datum;
    if (s.datum == null)
      throw new ApplicationException("Zeile " + nr + " hat kein lesbares Datum.");
    try
    {
      if (feld(z, kopf, "Betrag").isEmpty())
        throw new NumberFormatException();
      s.cent = WisoAbgleich.cent(Tabelle.zahl(feld(z, kopf, "Betrag")));
      String stand = feld(z, kopf, "Stand");
      r.stand = stand.isEmpty() ? null : WisoAbgleich.cent(Tabelle.zahl(stand));
    }
    catch (NumberFormatException e)
    {
      throw new ApplicationException("Zeile " + nr + " hat keinen lesbaren Betrag.");
    }
    s.name = feld(z, kopf, "Empfänger/Auftraggeber");
    Qif.zerlegen(s, feld(z, kopf, "Verwendungszweck"));
    s.art = wert(feld(z, kopf, "Buchungstext"), 500);
    s.iban = oder(wert(feld(z, kopf, "IBAN/KontoNr").replace(" ", ""), 40), s.iban);
    s.bic = oder(wert(feld(z, kopf, "BIC/BLZ").replace(" ", ""), 15), s.bic);
    s.referenz = oder(wert(feld(z, kopf, "End to End ID"), 100), s.referenz);
    s.kundenreferenz = oder(wert(feld(z, kopf, "Kundenreferenz"), 100), s.kundenreferenz);
    s.mandat = oder(wert(feld(z, kopf, "Mandatsreferenz"), 100), s.mandat);
    s.glaeubiger = oder(wert(feld(z, kopf, "Gläubiger ID").replace(" ", ""), 35), s.glaeubiger);
    s.name2 = oder(wert(feld(z, kopf, s.cent < 0 ? "Abw. Empfänger" : "Abw. Auftraggeber"), 255), s.name2);
    s.notiz = wert(feld(z, kopf, "Notiz"), 1000);
    s.kategorie = pfade.aufloesen(feld(z, kopf, "Kategorie"), feld(z, kopf, "Kategorie (lang)"));
    return r;
  }

  /** Leer, wenn nichts Brauchbares darin steht oder der Wert nicht in das Feld von Hibiscus passt. */
  private static String wert(String s, int laenge)
  {
    String k = s.toUpperCase(Locale.ROOT);
    return s.isEmpty() || s.length() > laenge || k.equals("NOTPROVIDED") || k.equals("NONREF") || k.equals("KEINE") ? null : s;
  }

  private static String oder(String a, String b)
  {
    return a != null ? a : b;
  }

  private static void fertig(Konto k) throws ApplicationException
  {
    List<Roh> l = new ArrayList<>();
    Set<String> ids = new HashSet<>();
    for (int i = 0; i < k.zeilen.size();)
    {
      Roh r = k.zeilen.get(i);
      int bis = gruppe(k.zeilen, i);
      if (!r.id.isEmpty() && !ids.add(r.id))
        throw nichtVerstanden(r);
      if (bis - i > 1)
        r = zusammen(k.zeilen.subList(i, bis));
      else if (r.geteilt())
        throw nichtVerstanden(r);
      l.add(r);
      i = bis;
    }
    stand(k, l);
    for (Roh r : l)
    {
      r.satz.stand = r.stand;
      r.satz.zeile = r.zeile;
      k.saetze.add(r.satz);
    }
    // Innerhalb eines Tages bleibt die Reihenfolge aus WISO erhalten
    if (l.get(0).satz.valuta.isAfter(l.get(l.size() - 1).satz.valuta))
      Collections.reverse(k.saetze);
    k.saetze.sort((a, b) -> a.datum.compareTo(b.datum));
    k.zeilen.clear();
  }

  private static ApplicationException nichtVerstanden(Roh r)
  {
    return new ApplicationException("Die aufgeteilte Buchung in Zeile " + r.zeile + " ist nicht vollständig. "
        + "Bitte beim Export in WISO die Frage nach den Splitbuchungen mit Ja beantworten und keinen Filter setzen.");
  }

  /** Ende der Zeilen, die zu einer aufgeteilten Buchung gehoeren. */
  private static int gruppe(List<Roh> l, int ab)
  {
    Roh a = l.get(ab);
    int bis = ab + 1;
    while (bis < l.size() && !a.id.isEmpty() && (l.get(bis).id.isEmpty() || l.get(bis).id.equals(a.id)))
      ++bis;
    if (bis > ab + 1 || (a.stand == null && !a.geteilt()))
      return bis;
    // Teile haben eine eigene Nummer, aber keinen eigenen Kontostand
    long rest = a.satz.cent;
    for (int i = ab + 1; i < l.size(); ++i)
    {
      Roh b = l.get(i);
      if (!b.satz.datum.equals(a.satz.datum) || b.geteilt() || (b.stand != null && !b.stand.equals(a.stand)))
        break;
      rest -= b.satz.cent;
      // Teilbetraege koennen sich zwischendurch aufheben, deshalb bis zur letzten Zeile ohne Kontostand
      boolean weiter = a.stand != null && i + 1 < l.size() && l.get(i + 1).stand == null && l.get(i + 1).satz.datum.equals(a.satz.datum);
      if (rest == 0 && !weiter && (i > ab + 1 || a.geteilt() || einzigerTeil(a, b)))
        return i + 1;
    }
    return bis;
  }

  /**
   * true, wenn b der einzige Teil von a ist, obwohl a nicht "Splitbuchung" heisst. Eine zweite Buchung ueber denselben Betrag
   * haette einen eigenen Kontostand.
   */
  private static boolean einzigerTeil(Roh a, Roh b)
  {
    if (a.stand == null || a.satz.cent == 0 || a.satz.cent != b.satz.cent)
      return false;
    // Auch eine vorgemerkte Buchung hat keinen Kontostand, aber einen anderen Partner oder eigene Angaben
    return b.stand != null || b.satz.name.isEmpty() || b.satz.name.equals(a.satz.name) || (b.satz.iban == null && b.satz.art == null);
  }

  /** Macht aus den Zeilen eine Buchung mit Teilen. Die Gesamtbuchung kann als eigene Zeile dabei sein. */
  private static Roh zusammen(List<Roh> zeilen) throws ApplicationException
  {
    long summe = zeilen.stream().mapToLong(r -> r.satz.cent).sum();
    Roh ganz = zeilen.get(0).geteilt() ? zeilen.get(0) : null;
    if (ganz == null && zeilen.size() > 2)
      for (Roh r : zeilen)
        if (ganz == null && r.satz.cent * 2 == summe)
          ganz = r;
    if (ganz == null && zeilen.size() == 2 && einzigerTeil(zeilen.get(0), zeilen.get(1))
        && (zeilen.get(1).stand == null || !zeilen.get(0).id.equals(zeilen.get(1).id)))
      ganz = zeilen.get(0);
    // Zeilen ohne Nummer gehoeren nur dazu, wenn die Summe stimmt
    if (ganz == null && zeilen.stream().anyMatch(r -> r.id.isEmpty()))
      throw nichtVerstanden(zeilen.get(0));
    Roh e = new Roh();
    Roh vorn = ganz != null ? ganz : zeilen.get(0);
    e.zeile = vorn.zeile;
    e.id = vorn.id;
    e.stand = vorn.stand;
    List<Qif.Satz> teile = new ArrayList<>();
    for (Roh r : zeilen)
      if (r != ganz)
        teile.add(r.satz);
    if (ganz != null && teile.size() == 1 && teile.get(0).cent == ganz.satz.cent)
    {
      // Nichts aufzuteilen: eine Buchung mit der Kategorie des Teils
      Qif.Satz t = teile.get(0);
      e.satz = ganz.satz;
      if (!t.kategorie.isEmpty() || ganz.geteilt())
        e.satz.kategorie = t.kategorie;
      if (e.satz.name.isEmpty())
        e.satz.name = t.name;
      if (e.satz.zweck.isEmpty())
        e.satz.zweck = t.zweck;
      if (e.satz.notiz == null)
        e.satz.notiz = t.notiz;
      return e;
    }
    e.satz = Qif.aufgeteilt(vorn.satz, ganz != null ? ganz.satz.cent : summe, teile);
    return e;
  }

  /**
   * Vergleicht die Spalte "Stand" Zeile fuer Zeile mit den Buchungen. Innerhalb weniger Tage kann WISO anders sortieren, das
   * gleicht sich wieder aus. Bleibt ein Unterschied bestehen, fehlen dort Buchungen in der Datei.
   */
  private static void stand(Konto k, List<Roh> l)
  {
    List<Roh> x = new ArrayList<>(l);
    if (x.get(0).satz.valuta.isAfter(x.get(x.size() - 1).satz.valuta))
      Collections.reverse(x);
    else if (x.size() > 1 && x.get(0).satz.valuta.equals(x.get(x.size() - 1).satz.valuta) && x.get(0).stand != null && x.get(1).stand != null
        && x.get(0).stand - x.get(0).satz.cent == x.get(1).stand)
      Collections.reverse(x);
    // Stand vor der ersten Buchung, wie er sich aus jeder einzelnen Zeile ergibt
    List<Long> vor = new ArrayList<>();
    List<Integer> mit = new ArrayList<>();
    long summe = 0;
    for (int i = 0; i < x.size(); ++i)
    {
      Roh r = x.get(i);
      summe += r.satz.cent;
      if (r.stand == null)
        continue;
      vor.add(r.stand - summe);
      mit.add(i);
    }
    if (vor.isEmpty())
      return;
    // Abschnitte mit gleichem Wert, kurze Abweichungen uebergangen
    Long stufe = null;
    int ende = -1;
    for (int i = 0; i < vor.size();)
    {
      int j = i;
      while (j < vor.size() && vor.get(j).equals(vor.get(i)))
        ++j;
      if (j - i >= bleibt(vor.size()) || vor.get(i).equals(stufe))
      {
        if (stufe == null)
          k.anfang = vor.get(i);
        else if (!vor.get(i).equals(stufe))
        {
          int a = mit.get(ende);
          int b = mit.get(i);
          Sprung s = new Sprung(x.get(a).satz.valuta, x.get(b).satz.valuta, vor.get(i) - stufe);
          for (int n = Math.max(0, a - 8); n < Math.min(x.size(), b + 9); ++n)
            s.umgebung.add(x.get(n).satz);
          for (int n = 0; n < b; ++n)
            x.get(n).satz.versatz -= s.cent;
          k.spruenge.add(s);
        }
        stufe = vor.get(i);
        ende = j - 1;
      }
      i = j;
    }
    k.standPasstNicht = k.anfang == null;
  }
}
