import java.time.LocalDate;
import java.util.*;
import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.rechnung.*;
import de.stefaktiv.hibiscus.haushalt.rechnung.WisoAbgleich.Status;

/** Prueft das Lesen der QIF-Datei und den Abgleich. Alle Daten sind erfunden. */
public class WisoTest
{
  static int n, id;
  static void gleich(String was, Object soll, Object ist) { n++; if (!Objects.equals(soll, ist)) throw new AssertionError(was + ": " + ist + " statt " + soll); }
  static LocalDate d(String s) { return LocalDate.parse(s); }
  static Buchung b(String t, double betrag, String name, double saldo)
  {
    Buchung b = new Buchung(); b.id = ++id; b.datum = b.valuta = d(t); b.betrag = betrag; b.name = name; b.zweck = ""; b.saldo = saldo; return b;
  }
  static String q(String t, String betrag, String name) { return "D" + t + "\r\nT" + betrag + "\r\nP" + name + "\r\nNKeine Angabe\r\nMText\r\nLHaus:Strom\r\n^\r\n"; }
  static void fehler(String was, String text, String teil) { try { Qif.lesen(text); } catch (de.willuhn.util.ApplicationException e) { n++; if (e.getMessage().contains(teil)) return; throw new AssertionError(was + ": " + e.getMessage()); } throw new AssertionError(was); }

  public static void main(String[] a) throws Exception
  {
    String iban = "DE89370400440532013000"; // Beispiel-IBAN aus der Norm
    List<Qif.Satz> l = Qif.lesen("!Type:Bank\r\nD30.12.2026\r\nT-1.736,22\r\nPKartenfirma\r\nNKeine Angabe\r\nMRechnung 12 EREF: abc MREF: IPG:77:X CRED: DE98ZZZ09999999999 IBAN: " + iban
        + " BIC: COBADEFFXXX ABWA: Anderer Name\r\nLGeld:Karte:Privat\r\n^\r\nD30.12.2026\r\nT12,00\r\nPErster\r\nNLastschrift\r\nMIBAN: DE00123 bleibt\r\nLSteuer / Rest\r\n^\r\n"
        + "D1.2.2020\r\nT-50,00\r\nPMarkt\r\nMEinkauf\r\nLEssen\r\nSEssen\r\nEBrot\r\n$-30,00\r\nSHaus:Putzen\r\n$-15,00\r\n^\r\n");
    gleich("Anzahl", 3, l.size());
    Qif.Satz s = l.get(2);
    gleich("Reihenfolge am selben Tag", "Erster", l.get(1).name);
    gleich("Tausenderpunkt", -173622L, s.cent);
    gleich("Pfad", List.of("Geld", "Karte", "Privat"), s.kategorie);
    gleich("Felder", "abc|IPG:77:X|DE98ZZZ09999999999|" + iban + "|COBADEFFXXX|Anderer Name|Rechnung 12|null", s.referenz + "|" + s.mandat + "|" + s.glaeubiger + "|" + s.iban + "|" + s.bic + "|" + s.name2 + "|" + s.zweck + "|" + s.art);
    gleich("falsche IBAN bleibt im Text", "IBAN: DE00123 bleibt", l.get(1).zweck);
    gleich("Art", "Lastschrift", l.get(1).art);
    gleich("Schraegstrich", List.of("Steuer / Rest"), l.get(1).kategorie);
    List<Qif.Satz> t = l.get(0).teile;
    gleich("Teile", 3, t.size());
    gleich("Teilbetraege", List.of(-3000L, -1500L, -500L), List.of(t.get(0).cent, t.get(1).cent, t.get(2).cent));
    gleich("Teiltext", "Brot Einkauf", t.get(0).zweck);
    gleich("Notiz", "Teil 2 von 3 einer aufgeteilten Buchung über -50,00 €", t.get(1).notiz);
    // Umgebrochener Text, dessen Zeilen wie Felder beginnen
    s = Qif.lesen("!Type:Bank\nD01.02.2020\nT-5,00\nPName\nMZeile eins\nDanke\nTeil\nSommer\nLA\n^\n").get(0);
    gleich("Umbruch", "Zeile eins Danke Teil Sommer", s.zweck);
    gleich("ohne Abschluss", 1, Qif.lesen("!Type:Bank\nD01.02.2020\nT-5,00\nPName").size());
    gleich("anderes Konto ist keine Kategorie", List.of(), Qif.lesen("!Type:Bank\nD01.02.2020\nT5,00\nL[Sparbuch]\n^").get(0).kategorie);
    gleich("Kategorienliste uebergehen", 1, Qif.lesen("!Type:Cat\nNAuto\nE\n^\n!Type:Bank\nD01.02.2020\nT5,00\n^").size());
    fehler("CSV", "Datum;Betrag\n1;2", "keine QIF");
    fehler("zwei Konten", "!Type:Bank\n^\n!Type:Bank\n^", "mehrere Konten");
    fehler("Datum", "!Type:Bank\nDxx\nT5,00\n^", "ab Zeile 2 hat kein lesbares Datum");

    // Abgleich: 3 gleiche Zahlungen in WISO, 2 in Hibiscus
    l = Qif.lesen("!Type:Bank\n" + q("10.03.2026", "-10,00", "Stadtwerke") + q("05.03.2026", "-5,00", "Kiosk") + q("05.03.2026", "-5,00", "Kiosk") + q("05.03.2026", "-5,00", "Kiosk")
        + q("02.03.2026", "-7,00", "Alt") + q("01.03.2026", "100,00", "Lohn"));
    List<Buchung> h = List.of(b("2026-03-05", -5, "KIOSK GmbH", 83), b("2026-03-05", -5, "KIOSK GmbH", 78), b("2026-03-12", -10, "Stadtwerke Musterstadt", 68));
    WisoAbgleich w = new WisoAbgleich(l, h, d("2026-03-31"));
    gleich("neu", 3L, w.anzahl(Status.NEU));
    gleich("Kategorie dazu", 3L, w.anzahl(Status.KATEGORIE));
    gleich("Anfang", 0.0, w.anfang);
    gleich("Stand", 93.0, w.staende(w.eintraege.get(1))[0]);
    gleich("gemischter Tag", 78.0, w.staende(w.eintraege.stream().filter(e -> e.status == Status.NEU && e.satz.cent == -500).findFirst().get())[0]);
    gleich("kein Bruch", 0, w.brueche.size());
    w = new WisoAbgleich(l, h, d("2026-03-04"));
    gleich("spaeter", 1L, w.anzahl(Status.SPAETER));
    // Unsicher: gleicher Betrag, anderer Name, zwei Tage Abstand
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("10.03.2026", "-10,00", "Stadtwerke")), List.of(b("2026-03-12", -10, "Tankstelle", 0)), d("2026-03-31"));
    gleich("unsicher", 1L, w.anzahl(Status.UNSICHER));
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("10.03.2026", "-10,00", "Stadtwerke")), List.of(b("2026-03-19", -10, "Stadtwerke", 0)), d("2026-03-31"));
    gleich("zu weit weg", 1L, w.anzahl(Status.NEU));
    // Bruch: In Hibiscus fehlen 20 Euro, die auch WISO nicht kennt. Zweiter Tag absteigend geliefert
    w = new WisoAbgleich(Qif.lesen("!Type:Bank\n" + q("01.01.2026", "1,00", "X")), List.of(b("2026-03-01", 1, "A", 100), b("2026-03-03", 2, "C", 85), b("2026-03-03", 3, "B", 83)), d("2026-03-31"));
    gleich("Bruch", "2026-03-03 -20.0", w.brueche.get(0).datum + " " + w.brueche.get(0).differenz);
    gleich("ein Bruch", 1, w.brueche.size());
    // Ohne Bankdaten ab null, aufgeteilte Buchung mit laufendem Stand, danach zweiter Import
    l = Qif.lesen("!Type:Bank\nD01.02.2020\nT-50,00\nPMarkt\nSEssen\n$-30,00\nSHaus\n$-20,00\n^\nD01.01.2020\nT80,00\nPAnfang\n^");
    w = new WisoAbgleich(l, List.of(), d("2026-01-01"));
    gleich("Staende der Teile", "[50.0, 30.0]", Arrays.toString(w.staende(w.eintraege.get(1))));
    w = new WisoAbgleich(l, List.of(b("2020-01-01", 80, "Anfang", 80), b("2020-02-01", -30, "Markt", 50), b("2020-02-01", -20, "Markt", 30)), d("2026-01-01"));
    gleich("zweiter Import", 2L, w.anzahl(Status.DA));
    // Tempo
    StringBuilder sb = new StringBuilder("!Type:Bank\n");
    List<Buchung> viele = new ArrayList<>();
    for (int i = 0; i < 20000; ++i) { LocalDate x = d("2005-01-01").plusDays(i / 3); sb.append(q(x.getDayOfMonth() + "." + x.getMonthValue() + "." + x.getYear(), "-" + (i % 50) + ",00", "Laden " + i % 7)); if (i > 10000) viele.add(b(x.toString(), -(i % 50), "Laden " + i % 7, 1)); }
    long z = System.nanoTime();
    w = new WisoAbgleich(Qif.lesen(sb.toString()), viele, d("2030-01-01"));
    gleich("viele", 10001L, w.anzahl(Status.NEU));
    System.out.println("WisoTest: " + n + " Pruefungen bestanden, 20.000 Buchungen in " + (System.nanoTime() - z) / 1000000 + " ms");
  }
}
