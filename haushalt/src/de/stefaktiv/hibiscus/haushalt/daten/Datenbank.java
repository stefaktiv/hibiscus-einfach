/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

import java.nio.charset.Charset;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.stefaktiv.hibiscus.haushalt.rechnung.Zeichen;
import de.stefaktiv.hibiscus.haushalt.rechnung.Partner;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;
import de.willuhn.jameica.hbci.HBCI;
import de.willuhn.jameica.hbci.rmi.DBSupport;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.server.HBCIDBServiceImpl;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil.Tag;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Zugriff auf die eigenen Tabellen. Sie liegen in der Datenbank von Hibiscus (H2 oder MariaDB)
 * und beginnen alle mit "haushalt_". Tabellen von Hibiscus werden hier nur gelesen.
 */
public final class Datenbank
{
  /** Eigene Tabellen, die neueste zuletzt. Laeuft mit H2 und MariaDB/MySQL. */
  static final String[] TABELLEN = {
    "CREATE TABLE IF NOT EXISTS haushalt_zaehler (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, bezeichnung VARCHAR(100) NOT NULL,"
      + " art VARCHAR(20) NOT NULL, einheit VARCHAR(20), nummer VARCHAR(100), abrechnungsmonat INT NOT NULL,"
      + " kategorie_id VARCHAR(20), aktiv INT NOT NULL, notiz VARCHAR(1000))",
    "CREATE TABLE IF NOT EXISTS haushalt_stand (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, zaehler_id INT NOT NULL,"
      + " datum DATE NOT NULL, stand DECIMAL(15,4) NOT NULL, wechsel INT NOT NULL, notiz VARCHAR(1000),"
      + " CONSTRAINT uk_haushalt_stand UNIQUE (zaehler_id, datum, wechsel),"
      + " CONSTRAINT fk_haushalt_stand FOREIGN KEY (zaehler_id) REFERENCES haushalt_zaehler (id) ON DELETE CASCADE)",
    "CREATE TABLE IF NOT EXISTS haushalt_tarif (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, zaehler_id INT NOT NULL,"
      + " gueltig_ab DATE NOT NULL, arbeitspreis DECIMAL(12,6) NOT NULL, grundpreis DECIMAL(12,4) NOT NULL,"
      + " abschlag DECIMAL(12,2) NOT NULL, brennwert DECIMAL(10,5) NOT NULL, zustandszahl DECIMAL(10,5) NOT NULL,"
      + " CONSTRAINT uk_haushalt_tarif UNIQUE (zaehler_id, gueltig_ab),"
      + " CONSTRAINT fk_haushalt_tarif FOREIGN KEY (zaehler_id) REFERENCES haushalt_zaehler (id) ON DELETE CASCADE)",
    "CREATE TABLE IF NOT EXISTS haushalt_posten (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, bezeichnung VARCHAR(100) NOT NULL,"
      + " betrag DECIMAL(12,2) NOT NULL, monate INT NOT NULL, faellig DATE NOT NULL, ende DATE, toleranz_prozent DECIMAL(6,2) NOT NULL,"
      + " toleranz_tage INT NOT NULL, streng INT NOT NULL, ausgeblendet INT NOT NULL, name VARCHAR(255), iban VARCHAR(50),"
      + " glaeubiger VARCHAR(50), mandat VARCHAR(100), suchtext VARCHAR(255), notiz VARCHAR(1000))",
    // Zuordnung von Hand. posten_id 0 = gehoert zu keiner regelmaessigen Zahlung
    "CREATE TABLE IF NOT EXISTS haushalt_umsatz (umsatz_id INT NOT NULL PRIMARY KEY, posten_id INT NOT NULL)",
    "CREATE TABLE IF NOT EXISTS haushalt_budget (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, kategorie_id VARCHAR(20) NOT NULL,"
      + " betrag DECIMAL(12,2) NOT NULL, jahr INT NOT NULL, CONSTRAINT uk_haushalt_budget UNIQUE (kategorie_id))",
    // Aufgeteilte Umsaetze. Ohne Fremdschluessel, damit Hibiscus Umsaetze und Kategorien weiter ungehindert loeschen kann
    "CREATE TABLE IF NOT EXISTS haushalt_teil (umsatz_id INT NOT NULL, nr INT NOT NULL, betrag DECIMAL(12,2) NOT NULL,"
      + " kategorie_id VARCHAR(20), notiz VARCHAR(1000), PRIMARY KEY (umsatz_id, nr))",
    "CREATE TABLE IF NOT EXISTS haushalt_regel (id INT NOT NULL AUTO_INCREMENT PRIMARY KEY, bezeichnung VARCHAR(100) NOT NULL,"
      + " konto_id INT, name VARCHAR(255), iban VARCHAR(50), glaeubiger VARCHAR(50), mandat VARCHAR(100), suchtext VARCHAR(255),"
      + " gueltig_ab DATE NOT NULL, aktiv INT NOT NULL)",
    // Ohne Betrag = der Rest
    "CREATE TABLE IF NOT EXISTS haushalt_regel_teil (regel_id INT NOT NULL, nr INT NOT NULL, betrag DECIMAL(12,2),"
      + " kategorie_id VARCHAR(20), notiz VARCHAR(1000), PRIMARY KEY (regel_id, nr))",
    // Umsaetze, die auf Wunsch des Benutzers ungeteilt bleiben
    "CREATE TABLE IF NOT EXISTS haushalt_ungeteilt (umsatz_id INT NOT NULL PRIMARY KEY)",
    // Dieselbe Zahlung auf zwei Konten. gruppe = ID der Abbuchung, 0 = soll nicht verknuepft werden. rolle siehe verbund()
    "CREATE TABLE IF NOT EXISTS haushalt_verbund (umsatz_id INT NOT NULL PRIMARY KEY, gruppe INT NOT NULL, rolle INT NOT NULL)",
    // Kreditkartenabrechnungen, sonst genauso. Eigene Tabelle, weil ein Kartenumsatz auch eine Zahlung ueber PayPal sein kann
    "CREATE TABLE IF NOT EXISTS haushalt_abrechnung (umsatz_id INT NOT NULL PRIMARY KEY, gruppe INT NOT NULL, rolle INT NOT NULL)" };

  private static final String ZAEHLER_NEU =
      "INSERT INTO haushalt_zaehler (bezeichnung,art,einheit,nummer,abrechnungsmonat,kategorie_id,aktiv,notiz) VALUES (?,?,?,?,?,?,?,?)";
  private static final String TARIF_NEU =
      "INSERT INTO haushalt_tarif (zaehler_id,gueltig_ab,arbeitspreis,grundpreis,abschlag,brennwert,zustandszahl) VALUES (?,?,?,?,?,?,?)";

  /** Zusammengehoerige Daten beim Einlesen. */
  public static class Paket
  {
    final Zaehler zaehler;
    final List<Stand> staende;
    final List<Tarif> tarife;

    public Paket(Zaehler zaehler, List<Stand> staende, List<Tarif> tarife)
    {
      this.zaehler = zaehler;
      this.staende = staende;
      this.tarife = tarife;
    }
  }

  private static boolean bereit = false;
  private static boolean zeichensatzBekannt;
  /** null = alles ausser Emojis. */
  private static Charset zeichensatz;

  private Datenbank()
  {
  }

  private static Connection verbinden() throws Exception
  {
    HBCIDBServiceImpl db = (HBCIDBServiceImpl) Application.getServiceFactory().lookup(HBCI.class, "database");
    DBSupport d = db.getDriver();
    Class.forName(d.getJdbcDriver());
    return DriverManager.getConnection(d.getJdbcUrl(), d.getJdbcUsername(), d.getJdbcPassword());
  }

  /** Legt fehlende Tabellen an. */
  public static synchronized void vorbereiten() throws ApplicationException
  {
    if (bereit)
      return;
    try (Connection c = verbinden(); Statement s = c.createStatement())
    {
      if (!vorhanden(s))
      {
        Logger.info("Haushalt: lege Tabellen an");
        for (String sql : TABELLEN)
          s.execute(sql);
      }
      bereit = true;
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Datenbank nicht bereit", e);
      throw new ApplicationException("Die Tabellen für den Haushalt fehlen und konnten nicht angelegt werden. "
          + "Der Datenbank-Benutzer braucht dafür das Recht CREATE. Meldung: " + e.getMessage(), e);
    }
  }

  /** Was die Tabelle mit den Umsaetzen nicht speichern kann, faellt weg oder wird ersetzt. Sonst bricht die Datenbank ab. */
  public static String sauber(String s)
  {
    if (!zeichensatzBekannt)
    {
      zeichensatzBekannt = true;
      try (Connection c = verbinden(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT character_set_name FROM information_schema.columns "
          + "WHERE table_schema=DATABASE() AND table_name='umsatz' AND column_name='zweck'"))
      {
        String name = rs.next() ? leer(rs.getString(1)) : "";
        Logger.info("Haushalt: Zeichensatz der Umsaetze " + name);
        if (name.equals("latin1"))
          zeichensatz = Charset.forName("windows-1252");
        else if (name.equals("latin9") || name.equals("ascii"))
          zeichensatz = Charset.forName(name.equals("ascii") ? "US-ASCII" : "ISO-8859-15");
      }
      catch (Exception e)
      {
        // Die eingebaute Datenbank kennt diese Abfrage nicht und speichert alles
        Logger.debug("Haushalt: kein Zeichensatz: " + e.getMessage());
      }
    }
    return Zeichen.sauber(s, zeichensatz);
  }

  private static boolean vorhanden(Statement s)
  {
    // Die zuletzt angelegte Tabelle genuegt als Kennzeichen
    try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM haushalt_abrechnung"))
    {
      return true;
    }
    catch (SQLException e)
    {
      return false;
    }
  }

  private interface Zeile<T>
  {
    T lesen(ResultSet rs) throws SQLException;
  }

  private static <T> List<T> liste(String sql, Zeile<T> z, Object... werte) throws ApplicationException
  {
    vorbereiten();
    try (Connection c = verbinden(); PreparedStatement p = c.prepareStatement(sql))
    {
      setzen(p, werte);
      List<T> l = new ArrayList<>();
      try (ResultSet rs = p.executeQuery())
      {
        while (rs.next())
          l.add(z.lesen(rs));
      }
      return l;
    }
    catch (Exception e)
    {
      throw fehler("gelesen", e);
    }
  }

  private static void setzen(PreparedStatement p, Object... werte) throws SQLException
  {
    for (int i = 0; i < werte.length; ++i)
    {
      if (werte[i] == null)
        p.setNull(i + 1, Types.VARCHAR);
      else
        p.setObject(i + 1, werte[i] instanceof String ? sauber((String) werte[i]) : werte[i]);
    }
  }

  private static ApplicationException fehler(String was, Exception e)
  {
    Logger.error("Haushalt: Daten konnten nicht " + was + " werden", e);
    return new ApplicationException("Die Daten konnten nicht " + was + " werden: " + e.getMessage(), e);
  }

  /** Fuehrt eine Aenderung aus und liefert die neue ID oder 0. */
  private static int aendern(String sql, Object... werte) throws ApplicationException
  {
    vorbereiten();
    try (Connection c = verbinden(); PreparedStatement p = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS))
    {
      c.setAutoCommit(true);
      setzen(p, werte);
      p.executeUpdate();
      if (!sql.startsWith("INSERT"))
        return 0;
      try (ResultSet rs = p.getGeneratedKeys())
      {
        return rs.next() ? rs.getInt(1) : 0;
      }
    }
    catch (Exception e)
    {
      throw fehler("gespeichert", e);
    }
  }

  public static List<Zaehler> zaehler() throws ApplicationException
  {
    return liste("SELECT * FROM haushalt_zaehler ORDER BY aktiv DESC, bezeichnung, id", rs -> {
      Zaehler z = new Zaehler();
      z.id = rs.getInt("id");
      z.bezeichnung = rs.getString("bezeichnung");
      try
      {
        z.art = Zaehlerart.valueOf(rs.getString("art"));
      }
      catch (IllegalArgumentException e)
      {
        z.art = Zaehlerart.SONSTIGES;
      }
      z.einheit = rs.getString("einheit");
      z.nummer = rs.getString("nummer");
      z.abrechnungsmonat = rs.getInt("abrechnungsmonat");
      z.kategorieId = rs.getString("kategorie_id");
      z.aktiv = rs.getInt("aktiv") == 1;
      z.notiz = rs.getString("notiz");
      return z;
    });
  }

  public static void speichern(Zaehler z) throws ApplicationException
  {
    if (z.bezeichnung == null || z.bezeichnung.isBlank())
      throw new ApplicationException("Bitte eine Bezeichnung eingeben.");
    if (z.id == 0)
      z.id = aendern(ZAEHLER_NEU, z.bezeichnung, z.art.name(), z.einheit, z.nummer, z.abrechnungsmonat, z.kategorieId, z.aktiv ? 1 : 0, z.notiz);
    else
      aendern("UPDATE haushalt_zaehler SET bezeichnung=?,art=?,einheit=?,nummer=?,abrechnungsmonat=?,kategorie_id=?,aktiv=?,notiz=? WHERE id=?",
          z.bezeichnung, z.art.name(), z.einheit, z.nummer, z.abrechnungsmonat, z.kategorieId, z.aktiv ? 1 : 0, z.notiz, z.id);
  }

  /** Loescht den Zaehler samt Staenden und Preisen. */
  public static void loeschen(Zaehler z) throws ApplicationException
  {
    aendern("DELETE FROM haushalt_zaehler WHERE id=?", z.id);
  }

  public static List<Stand> staende(int zaehlerId) throws ApplicationException
  {
    return liste("SELECT * FROM haushalt_stand WHERE zaehler_id=? ORDER BY datum, wechsel", rs -> {
      Stand s = new Stand(rs.getDate("datum").toLocalDate(), rs.getDouble("stand"), rs.getInt("wechsel") == 1);
      s.id = rs.getInt("id");
      s.zaehlerId = rs.getInt("zaehler_id");
      s.notiz = rs.getString("notiz");
      return s;
    }, zaehlerId);
  }

  /** Speichert mehrere Staende gemeinsam: entweder alle oder keinen. */
  public static void speichern(List<Stand> staende) throws ApplicationException
  {
    gemeinsam(c -> staende(c, staende));
  }

  /** Speichert neue Staende und Preise, bei Bedarf mit neuem Zaehler: entweder alles oder nichts. */
  public static void uebernehmen(List<Paket> pakete) throws ApplicationException
  {
    gemeinsam(c -> {
      for (Paket x : pakete)
      {
        Zaehler z = x.zaehler;
        int id = z.id;
        if (id == 0)
          id = einfuegen(c, ZAEHLER_NEU, z.bezeichnung, z.art.name(), z.einheit, z.nummer, z.abrechnungsmonat, z.kategorieId,
              z.aktiv ? 1 : 0, z.notiz);
        for (Stand s : x.staende)
          s.zaehlerId = id;
        staende(c, x.staende);
        for (Tarif t : x.tarife)
          einfuegen(c, TARIF_NEU, id, Date.valueOf(t.ab), t.arbeitspreis, t.grundpreis, t.abschlag, t.brennwert, t.zustandszahl);
      }
    });
  }

  private static int einfuegen(Connection c, String sql, Object... werte) throws SQLException
  {
    try (PreparedStatement p = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS))
    {
      setzen(p, werte);
      p.executeUpdate();
      try (ResultSet rs = p.getGeneratedKeys())
      {
        if (!rs.next())
          throw new SQLException("Keine ID erhalten");
        return rs.getInt(1);
      }
    }
  }

  private static void staende(Connection c, List<Stand> staende) throws SQLException
  {
    for (Stand s : staende)
    {
      String sql = s.id == 0 ? "INSERT INTO haushalt_stand (datum,stand,wechsel,notiz,zaehler_id) VALUES (?,?,?,?,?)"
          : "UPDATE haushalt_stand SET datum=?,stand=?,wechsel=?,notiz=?,zaehler_id=? WHERE id=" + s.id;
      try (PreparedStatement p = c.prepareStatement(sql))
      {
        setzen(p, Date.valueOf(s.datum), s.stand, s.wechsel ? 1 : 0, s.notiz, s.zaehlerId);
        p.executeUpdate();
      }
    }
  }

  private interface Schritt
  {
    void tun(Connection c) throws SQLException;
  }

  private static void gemeinsam(Schritt schritt) throws ApplicationException
  {
    vorbereiten();
    try (Connection c = verbinden())
    {
      c.setAutoCommit(false);
      try
      {
        schritt.tun(c);
        c.commit();
      }
      catch (Exception e)
      {
        c.rollback();
        throw e;
      }
    }
    catch (Exception e)
    {
      throw fehler("gespeichert", e);
    }
  }

  public static void loeschen(Stand s) throws ApplicationException
  {
    aendern("DELETE FROM haushalt_stand WHERE id=?", s.id);
  }

  public static List<Tarif> tarife(int zaehlerId) throws ApplicationException
  {
    return liste("SELECT * FROM haushalt_tarif WHERE zaehler_id=? ORDER BY gueltig_ab", rs -> {
      Tarif t = new Tarif();
      t.id = rs.getInt("id");
      t.zaehlerId = rs.getInt("zaehler_id");
      t.ab = rs.getDate("gueltig_ab").toLocalDate();
      t.arbeitspreis = rs.getDouble("arbeitspreis");
      t.grundpreis = rs.getDouble("grundpreis");
      t.abschlag = rs.getDouble("abschlag");
      t.brennwert = rs.getDouble("brennwert");
      t.zustandszahl = rs.getDouble("zustandszahl");
      return t;
    }, zaehlerId);
  }

  public static void speichern(Tarif t) throws ApplicationException
  {
    if (t.id == 0)
      t.id = aendern(TARIF_NEU, t.zaehlerId, Date.valueOf(t.ab), t.arbeitspreis, t.grundpreis, t.abschlag, t.brennwert, t.zustandszahl);
    else
      aendern("UPDATE haushalt_tarif SET gueltig_ab=?,arbeitspreis=?,grundpreis=?,abschlag=?,brennwert=?,zustandszahl=? WHERE id=?",
          Date.valueOf(t.ab), t.arbeitspreis, t.grundpreis, t.abschlag, t.brennwert, t.zustandszahl, t.id);
  }

  public static void loeschen(Tarif t) throws ApplicationException
  {
    aendern("DELETE FROM haushalt_tarif WHERE id=?", t.id);
  }

  // ---------------------------------------------------------------- Regelmaessige Zahlungen

  public static List<Posten> posten() throws ApplicationException
  {
    return liste("SELECT * FROM haushalt_posten ORDER BY bezeichnung, id", rs -> {
      Posten p = new Posten();
      p.id = rs.getInt("id");
      p.bezeichnung = rs.getString("bezeichnung");
      p.betrag = rs.getDouble("betrag");
      p.monate = rs.getInt("monate");
      p.faellig = rs.getDate("faellig").toLocalDate();
      p.ende = rs.getDate("ende") == null ? null : rs.getDate("ende").toLocalDate();
      p.toleranzProzent = rs.getDouble("toleranz_prozent");
      p.toleranzTage = rs.getInt("toleranz_tage");
      p.streng = rs.getInt("streng") == 1;
      p.ausgeblendet = rs.getInt("ausgeblendet") == 1;
      p.name = rs.getString("name");
      p.iban = rs.getString("iban");
      p.glaeubiger = rs.getString("glaeubiger");
      p.mandat = rs.getString("mandat");
      p.suchtext = rs.getString("suchtext");
      p.notiz = rs.getString("notiz");
      return p;
    });
  }

  /** Speichert mehrere regelmaessige Zahlungen gemeinsam: entweder alle oder keine. */
  public static void speichernPosten(List<Posten> posten) throws ApplicationException
  {
    gemeinsam(c -> {
      for (Posten p : posten)
      {
        String sql = p.id == 0
            ? "INSERT INTO haushalt_posten (bezeichnung,betrag,monate,faellig,ende,toleranz_prozent,toleranz_tage,streng,ausgeblendet,"
                + "name,iban,glaeubiger,mandat,suchtext,notiz) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            : "UPDATE haushalt_posten SET bezeichnung=?,betrag=?,monate=?,faellig=?,ende=?,toleranz_prozent=?,toleranz_tage=?,streng=?,"
                + "ausgeblendet=?,name=?,iban=?,glaeubiger=?,mandat=?,suchtext=?,notiz=? WHERE id=" + p.id;
        Object[] werte = { p.bezeichnung, p.betrag, p.monate, Date.valueOf(p.faellig), p.ende == null ? null : Date.valueOf(p.ende),
            p.toleranzProzent, p.toleranzTage, p.streng ? 1 : 0, p.ausgeblendet ? 1 : 0, p.name, p.iban, p.glaeubiger, p.mandat, p.suchtext,
            p.notiz };
        if (p.id == 0)
          p.id = einfuegen(c, sql, werte);
        else
          ausfuehren(c, sql, werte);
      }
    });
  }

  public static void loeschen(Posten p) throws ApplicationException
  {
    gemeinsam(c -> {
      ausfuehren(c, "DELETE FROM haushalt_umsatz WHERE posten_id=?", p.id);
      ausfuehren(c, "DELETE FROM haushalt_posten WHERE id=?", p.id);
    });
  }

  private static void ausfuehren(Connection c, String sql, Object... werte) throws SQLException
  {
    try (PreparedStatement p = c.prepareStatement(sql))
    {
      setzen(p, werte);
      p.executeUpdate();
    }
  }

  /** Zuordnungen von Hand: Umsatz-ID und Posten-ID, 0 = keine. */
  public static Map<Integer, Integer> vonHand() throws ApplicationException
  {
    Map<Integer, Integer> m = new HashMap<>();
    for (int[] x : liste("SELECT umsatz_id, posten_id FROM haushalt_umsatz", rs -> new int[] { rs.getInt(1), rs.getInt(2) }))
      m.put(x[0], x[1]);
    return m;
  }

  /** @param postenId 0 = gehoert zu keiner, null = wieder automatisch zuordnen. */
  public static void zuordnen(List<Integer> umsaetze, Integer postenId) throws ApplicationException
  {
    gemeinsam(c -> {
      for (Integer u : umsaetze)
      {
        ausfuehren(c, "DELETE FROM haushalt_umsatz WHERE umsatz_id=?", u);
        if (postenId != null)
          ausfuehren(c, "INSERT INTO haushalt_umsatz (umsatz_id,posten_id) VALUES (?,?)", u, postenId);
      }
    });
  }

  // ---------------------------------------------------------------- Umsaetze von Hibiscus, nur lesend

  /**
   * Gebuchte Umsaetze ab einem Tag. Direkt per SQL, weil Hibiscus jeden Umsatz einzeln laedt.
   * Das dauert bei einer Datenbank im Netzwerk zu lange.
   */
  public static List<Buchung> buchungen(LocalDate ab) throws ApplicationException
  {
    List<Buchung> l = liste("SELECT id,konto_id,datum,betrag,empfaenger_name,empfaenger_name2,empfaenger_konto,zweck,zweck2,zweck3,flags,"
        + "mandateid,creditorid,kommentar,art,valuta,umsatztyp_id FROM umsatz WHERE datum>=? ORDER BY datum,id", rs -> {
          if ((rs.getInt("flags") & Umsatz.FLAG_NOTBOOKED) != 0)
            return null;
          Buchung b = new Buchung();
          b.id = rs.getInt("id");
          b.kontoId = rs.getInt("konto_id");
          b.datum = rs.getDate("datum").toLocalDate();
          b.betrag = rs.getDouble("betrag");
          b.name = (leer(rs.getString("empfaenger_name")) + " " + leer(rs.getString("empfaenger_name2"))).trim();
          b.iban = rs.getString("empfaenger_konto");
          b.zweck = (leer(rs.getString("zweck")) + "\n" + leer(rs.getString("zweck2")) + "\n" + leer(rs.getString("zweck3"))).trim();
          b.mandat = rs.getString("mandateid");
          b.glaeubiger = rs.getString("creditorid");
          b.art = rs.getString("art");
          b.valuta = rs.getDate("valuta").toLocalDate();
          b.kategorieId = rs.getString("umsatztyp_id");
          b.ausTeil = leer(rs.getString("kommentar")).matches("(?s)Teil \\d+ von \\d+ einer aufgeteilten Buchung .*");
          return b;
        }, Date.valueOf(ab));
    l.removeIf(b -> b == null);
    for (Buchung b : l)
      kennungen(b);
    return l;
  }

  /** Alle gebuchten Umsaetze eines Kontos fuer den Abgleich mit WISO. */
  public static List<Buchung> umsaetze(int kontoId) throws ApplicationException
  {
    List<Buchung> l = liste("SELECT id,datum,valuta,betrag,saldo,empfaenger_name,empfaenger_name2,empfaenger_konto,zweck,zweck2,zweck3,flags,"
        + "endtoendid,umsatztyp_id,txid FROM umsatz WHERE konto_id=? ORDER BY datum,id", rs -> {
          if ((rs.getInt("flags") & Umsatz.FLAG_NOTBOOKED) != 0)
            return null;
          Buchung b = new Buchung();
          b.id = rs.getInt("id");
          b.kontoId = kontoId;
          b.datum = rs.getDate("datum").toLocalDate();
          b.valuta = rs.getDate("valuta").toLocalDate();
          b.betrag = rs.getDouble("betrag");
          b.saldo = rs.getDouble("saldo");
          b.name = (leer(rs.getString("empfaenger_name")) + " " + leer(rs.getString("empfaenger_name2"))).trim();
          b.iban = rs.getString("empfaenger_konto");
          b.zweck = leer(rs.getString("zweck")) + leer(rs.getString("zweck2")) + leer(rs.getString("zweck3"));
          b.referenz = rs.getString("endtoendid");
          b.code = rs.getString("txid");
          b.kategorieFest = rs.getString("umsatztyp_id") != null;
          return b;
        }, kontoId);
    l.removeIf(b -> b == null);
    Set<Integer> geteilt = teile().keySet();
    for (Buchung b : l)
      b.geteilt = geteilt.contains(b.id);
    return l;
  }

  /** IDs der Umsaetze, die genau dieser Kategorie fest zugeordnet sind. null = keiner. */
  static List<Integer> umsaetzeMitKategorie(String kategorieId) throws ApplicationException
  {
    if (kategorieId == null)
      return liste("SELECT u.id FROM umsatz u JOIN haushalt_teil t ON t.umsatz_id=u.id AND t.nr=1 WHERE u.umsatztyp_id IS NULL", rs -> rs.getInt(1));
    return liste("SELECT id FROM umsatz WHERE umsatztyp_id=?", rs -> rs.getInt(1), Integer.valueOf(kategorieId));
  }

  /** Alle Umsaetze eines Kontos oder aller Konten fuer die Buchungsliste, auch vorgemerkte. Der aelteste zuerst. */
  public static List<Buchung> buchungsliste(Integer kontoId, LocalDate ab) throws ApplicationException
  {
    return liste("SELECT id,konto_id,datum,valuta,betrag,saldo,empfaenger_name,empfaenger_name2,zweck,zweck2,zweck3,flags,umsatztyp_id,kommentar"
        + " FROM umsatz WHERE valuta>=?" + (kontoId == null ? "" : " AND konto_id=" + kontoId) + " ORDER BY valuta,id", rs -> {
          Buchung b = new Buchung();
          b.id = rs.getInt("id");
          b.kontoId = rs.getInt("konto_id");
          b.datum = rs.getDate("datum").toLocalDate();
          b.valuta = rs.getDate("valuta").toLocalDate();
          b.betrag = rs.getDouble("betrag");
          b.saldo = rs.getDouble("saldo");
          b.name = (leer(rs.getString("empfaenger_name")) + " " + leer(rs.getString("empfaenger_name2"))).trim();
          b.zweck = (leer(rs.getString("zweck")) + " " + leer(rs.getString("zweck2")) + " " + leer(rs.getString("zweck3"))).replaceAll("\\s+", " ").trim();
          b.vorgemerkt = (rs.getInt("flags") & Umsatz.FLAG_NOTBOOKED) != 0;
          b.kategorieId = rs.getString("umsatztyp_id");
          b.notiz = rs.getString("kommentar");
          return b;
        }, Date.valueOf(ab));
  }

  /** Datum und Betrag aller gebuchten Umsaetze eines Kontos. */
  public static List<Buchung> bewegungen(int kontoId) throws ApplicationException
  {
    List<Buchung> l = liste("SELECT datum,betrag,flags FROM umsatz WHERE konto_id=?", rs -> {
      Buchung b = new Buchung();
      b.datum = rs.getDate("datum").toLocalDate();
      b.betrag = rs.getDouble("betrag");
      b.vorgemerkt = (rs.getInt("flags") & Umsatz.FLAG_NOTBOOKED) != 0;
      return b;
    }, kontoId);
    l.removeIf(b -> b.vorgemerkt);
    return l;
  }

  /** Aeltere Umsaetze haben Mandat und Glaeubiger-ID nur im Verwendungszweck. */
  private static void kennungen(Buchung b)
  {
    if (!b.zweck.contains("MREF") && !b.zweck.contains("CRED"))
      return;
    try
    {
      Map<Tag, String> tags = VerwendungszweckUtil.parse(b.zweck.split("\n"));
      if (leer(b.mandat).isBlank())
        b.mandat = tags.get(Tag.MREF);
      if (leer(b.glaeubiger).isBlank())
        b.glaeubiger = tags.get(Tag.CRED);
    }
    catch (Exception e)
    {
      Logger.debug("Haushalt: Verwendungszweck nicht lesbar: " + e.getMessage());
    }
  }

  private static String leer(String s)
  {
    return s == null ? "" : s;
  }

  /** Je Konto der Tag, bis zu dem die Umsaetze bekannt sind. */
  public static Map<Integer, LocalDate> kontostand() throws ApplicationException
  {
    Map<Integer, LocalDate> m = new HashMap<>();
    for (Object[] x : liste("SELECT id, saldo_datum FROM konto WHERE saldo_datum IS NOT NULL",
        rs -> new Object[] { rs.getInt(1), rs.getTimestamp(2).toLocalDateTime().toLocalDate() }))
      m.put((Integer) x[0], (LocalDate) x[1]);
    for (Object[] x : liste("SELECT konto_id, MAX(datum) FROM umsatz GROUP BY konto_id",
        rs -> new Object[] { rs.getInt(1), rs.getDate(2).toLocalDate() }))
      m.merge((Integer) x[0], (LocalDate) x[1], (a, b) -> a.isAfter(b) ? a : b);
    return m;
  }

  /** Jahr des ersten Umsatzes. */
  public static int erstesJahr() throws ApplicationException
  {
    Date d = liste("SELECT MIN(datum) FROM umsatz", rs -> rs.getDate(1)).get(0);
    return d == null ? LocalDate.now().getYear() : d.toLocalDate().getYear();
  }

  /** IBANs der eigenen Konten in der Schreibweise von Partner.eng(). */
  public static Set<String> eigeneIbans() throws ApplicationException
  {
    return new HashSet<>(liste("SELECT iban FROM konto WHERE iban IS NOT NULL AND iban<>''", rs -> Partner.eng(rs.getString(1))));
  }

  // ---------------------------------------------------------------- Aufgeteilte Umsaetze

  /** Teile je Umsatz-ID. Passt die Summe nicht mehr zum Umsatz, zaehlt die Aufteilung nicht. */
  public static Map<Integer, List<Teil>> teile() throws ApplicationException
  {
    Map<Integer, List<Teil>> m = new HashMap<>();
    Map<Integer, Long> rest = new HashMap<>();
    liste("SELECT t.umsatz_id,t.betrag,t.kategorie_id,t.notiz,u.betrag FROM haushalt_teil t JOIN umsatz u ON u.id=t.umsatz_id"
        + " ORDER BY t.umsatz_id,t.nr", rs -> {
          Teil t = new Teil(cent(rs.getDouble(2)), rs.getString(3), rs.getString(4));
          m.computeIfAbsent(rs.getInt(1), k -> new ArrayList<>()).add(t);
          rest.putIfAbsent(rs.getInt(1), cent(rs.getDouble(5)));
          rest.merge(rs.getInt(1), -t.cent, Long::sum);
          return t;
        });
    m.keySet().removeIf(id -> rest.get(id) != 0);
    return m;
  }

  /** Teile eines Umsatzes, auch wenn die Summe nicht mehr passt. */
  public static List<Teil> teile(int umsatzId) throws ApplicationException
  {
    return liste("SELECT betrag,kategorie_id,notiz FROM haushalt_teil WHERE umsatz_id=? ORDER BY nr",
        rs -> new Teil(cent(rs.getDouble(1)), rs.getString(2), rs.getString(3)), umsatzId);
  }

  /** Ersetzt die Aufteilung der Umsaetze. Eine leere Liste loescht sie. */
  public static void aufteilen(Map<Integer, List<Teil>> teile) throws ApplicationException
  {
    gemeinsam(c -> {
      for (Map.Entry<Integer, List<Teil>> e : teile.entrySet())
      {
        ausfuehren(c, "DELETE FROM haushalt_teil WHERE umsatz_id=?", e.getKey());
        ausfuehren(c, "DELETE FROM haushalt_ungeteilt WHERE umsatz_id=?", e.getKey());
        int nr = 0;
        for (Teil t : e.getValue())
          ausfuehren(c, "INSERT INTO haushalt_teil (umsatz_id,nr,betrag,kategorie_id,notiz) VALUES (?,?,?,?,?)", e.getKey(), ++nr,
              java.math.BigDecimal.valueOf(t.cent, 2), t.kategorieId, t.notiz);
      }
    });
  }

  /** Loescht die Aufteilung und merkt sich, dass Regeln und Vorschlaege den Umsatz in Ruhe lassen sollen. */
  public static void nichtAufteilen(int umsatzId) throws ApplicationException
  {
    gemeinsam(c -> {
      ausfuehren(c, "DELETE FROM haushalt_teil WHERE umsatz_id=?", umsatzId);
      ausfuehren(c, "DELETE FROM haushalt_ungeteilt WHERE umsatz_id=?", umsatzId);
      ausfuehren(c, "INSERT INTO haushalt_ungeteilt (umsatz_id) VALUES (?)", umsatzId);
    });
  }

  public static Set<Integer> ungeteilt() throws ApplicationException
  {
    return new HashSet<>(liste("SELECT umsatz_id FROM haushalt_ungeteilt", rs -> rs.getInt(1)));
  }

  // ---------------------------------------------------------------- Dieselbe Zahlung auf zwei Konten

  private static final int ABBUCHUNG = 0;
  private static final int ZAHLUNG = 1;
  private static final int EINZAHLUNG = 2;
  private static final String VERBUND = "haushalt_verbund";
  private static final String ABRECHNUNG = "haushalt_abrechnung";

  /** Je Gruppe die Verknuepfung. Fehlt ein Umsatz, weil er geloescht ist, oder passt die Summe nicht mehr, gilt sie nicht. */
  public static Map<Integer, Paar> verbund() throws ApplicationException
  {
    return verbund(VERBUND);
  }

  /** Dasselbe fuer Kreditkartenabrechnungen. */
  public static Map<Integer, Paar> abrechnungen() throws ApplicationException
  {
    return verbund(ABRECHNUNG);
  }

  private static Map<Integer, Paar> verbund(String tabelle) throws ApplicationException
  {
    Map<Integer, Paar> m = new HashMap<>();
    liste("SELECT v.gruppe,v.rolle,u.id,u.konto_id,u.datum,u.betrag,u.empfaenger_name,u.zweck,u.zweck2,u.zweck3,u.umsatztyp_id,u.art,u.valuta FROM " + tabelle + " v"
        + " JOIN umsatz u ON u.id=v.umsatz_id WHERE v.gruppe>0 ORDER BY u.datum,u.id", rs -> {
          Buchung b = new Buchung();
          b.id = rs.getInt(3);
          b.kontoId = rs.getInt(4);
          b.datum = rs.getDate(5).toLocalDate();
          b.betrag = rs.getDouble(6);
          b.name = leer(rs.getString(7));
          b.zweck = (leer(rs.getString(8)) + " " + leer(rs.getString(9)) + " " + leer(rs.getString(10))).replaceAll("\\s+", " ").trim();
          b.kategorieId = rs.getString(11);
          b.art = rs.getString(12);
          b.valuta = rs.getDate(13).toLocalDate();
          Paar x = m.computeIfAbsent(rs.getInt(1), k -> new Paar());
          if (rs.getInt(2) == ABBUCHUNG)
            x.abbuchung = b;
          else if (rs.getInt(2) == ZAHLUNG)
            x.zahlungen.add(b);
          else
            x.einzahlung = b;
          return b;
        });
    m.values().removeIf(x -> x.abbuchung == null || x.zahlungen.stream().mapToLong(b -> cent(b.betrag)).sum() != cent(x.abbuchung.betrag));
    return m;
  }

  /** Umsaetze, ueber die schon entschieden ist. */
  public static Set<Integer> verbundIds() throws ApplicationException
  {
    return ids(VERBUND);
  }

  public static Set<Integer> abrechnungIds() throws ApplicationException
  {
    return ids(ABRECHNUNG);
  }

  private static Set<Integer> ids(String tabelle) throws ApplicationException
  {
    Set<Integer> l = new HashSet<>(liste("SELECT umsatz_id FROM " + tabelle + " WHERE gruppe=0", rs -> rs.getInt(1)));
    for (Paar x : verbund(tabelle).values())
      Verknuepfungen.alle(x).forEach(b -> l.add(b.id));
    return l;
  }

  public static void verknuepfen(List<Paar> l) throws ApplicationException
  {
    verknuepfen(VERBUND, l);
  }

  public static void abrechnen(List<Paar> l) throws ApplicationException
  {
    verknuepfen(ABRECHNUNG, l);
  }

  private static void verknuepfen(String tabelle, List<Paar> l) throws ApplicationException
  {
    gemeinsam(c -> {
      for (Paar x : l)
      {
        for (Buchung b : Verknuepfungen.alle(x))
        {
          ausfuehren(c, "DELETE FROM " + tabelle + " WHERE umsatz_id=?", b.id);
          ausfuehren(c, "INSERT INTO " + tabelle + " (umsatz_id,gruppe,rolle) VALUES (?,?,?)", b.id, x.abbuchung.id,
              b == x.abbuchung ? ABBUCHUNG : b == x.einzahlung ? EINZAHLUNG : ZAHLUNG);
        }
      }
    });
  }

  /** Loest die Verknuepfung und merkt sich, dass die Zahlungen nicht zu dieser Abbuchung gehoeren. */
  public static void verbundLoesen(List<Paar> l) throws ApplicationException
  {
    loesen(VERBUND, l);
  }

  public static void abrechnungLoesen(List<Paar> l) throws ApplicationException
  {
    loesen(ABRECHNUNG, l);
  }

  private static void loesen(String tabelle, List<Paar> l) throws ApplicationException
  {
    gemeinsam(c -> {
      for (Paar x : l)
        for (Buchung b : Verknuepfungen.alle(x))
        {
          ausfuehren(c, "DELETE FROM " + tabelle + " WHERE umsatz_id=?", b.id);
          // Nur die Abbuchung ausnehmen, damit die Zahlung noch zu einer anderen passen kann
          if (b == x.abbuchung)
            ausfuehren(c, "INSERT INTO " + tabelle + " (umsatz_id,gruppe,rolle) VALUES (?,0,0)", b.id);
        }
    });
  }

  /** Alle Regeln mit ihren Teilen. */
  public static List<Regel> regeln() throws ApplicationException
  {
    List<Regel> l = liste("SELECT * FROM haushalt_regel ORDER BY bezeichnung,id", rs -> {
      Regel r = new Regel();
      r.id = rs.getInt("id");
      r.bezeichnung = rs.getString("bezeichnung");
      int k = rs.getInt("konto_id");
      r.kontoId = rs.wasNull() ? null : (Integer) k;
      r.name = rs.getString("name");
      r.iban = rs.getString("iban");
      r.glaeubiger = rs.getString("glaeubiger");
      r.mandat = rs.getString("mandat");
      r.suchtext = rs.getString("suchtext");
      r.ab = rs.getDate("gueltig_ab").toLocalDate();
      r.aktiv = rs.getInt("aktiv") == 1;
      return r;
    });
    Map<Integer, Regel> m = new HashMap<>();
    for (Regel r : l)
      m.put(r.id, r);
    liste("SELECT regel_id,betrag,kategorie_id,notiz FROM haushalt_regel_teil ORDER BY regel_id,nr", rs -> {
      Teil t = new Teil(cent(rs.getDouble(2)), rs.getString(3), rs.getString(4));
      t.rest = rs.getBigDecimal(2) == null;
      if (m.containsKey(rs.getInt(1)))
        m.get(rs.getInt(1)).teile.add(t);
      return t;
    });
    return l;
  }

  public static void speichern(Regel r) throws ApplicationException
  {
    gemeinsam(c -> {
      Object[] werte = { r.bezeichnung, r.kontoId, r.name, r.iban, r.glaeubiger, r.mandat, r.suchtext, Date.valueOf(r.ab), r.aktiv ? 1 : 0 };
      if (r.id == 0)
        r.id = einfuegen(c, "INSERT INTO haushalt_regel (bezeichnung,konto_id,name,iban,glaeubiger,mandat,suchtext,gueltig_ab,aktiv)"
            + " VALUES (?,?,?,?,?,?,?,?,?)", werte);
      else
        ausfuehren(c, "UPDATE haushalt_regel SET bezeichnung=?,konto_id=?,name=?,iban=?,glaeubiger=?,mandat=?,suchtext=?,gueltig_ab=?,aktiv=?"
            + " WHERE id=" + r.id, werte);
      ausfuehren(c, "DELETE FROM haushalt_regel_teil WHERE regel_id=?", r.id);
      int nr = 0;
      for (Teil t : r.teile)
        ausfuehren(c, "INSERT INTO haushalt_regel_teil (regel_id,nr,betrag,kategorie_id,notiz) VALUES (?,?,?,?,?)", r.id, ++nr,
            t.rest ? null : java.math.BigDecimal.valueOf(t.cent, 2), t.kategorieId, t.notiz);
    });
  }

  /** Loescht die Regel. Schon aufgeteilte Umsaetze bleiben aufgeteilt. */
  public static void loeschen(Regel r) throws ApplicationException
  {
    gemeinsam(c -> {
      ausfuehren(c, "DELETE FROM haushalt_regel_teil WHERE regel_id=?", r.id);
      ausfuehren(c, "DELETE FROM haushalt_regel WHERE id=?", r.id);
    });
  }

  private static long cent(double d)
  {
    return Math.round(d * 100);
  }

  // ---------------------------------------------------------------- Budgets

  public static List<Budget> budgets() throws ApplicationException
  {
    return liste("SELECT * FROM haushalt_budget ORDER BY id", rs -> {
      Budget b = new Budget();
      b.id = rs.getInt("id");
      b.kategorieId = rs.getString("kategorie_id");
      b.betrag = rs.getDouble("betrag");
      b.jahr = rs.getInt("jahr") == 1;
      return b;
    });
  }

  /** Ein Budget je Kategorie. Ein vorhandenes wird ersetzt. */
  public static void speichern(Budget b) throws ApplicationException
  {
    gemeinsam(c -> {
      ausfuehren(c, "DELETE FROM haushalt_budget WHERE kategorie_id=?", b.kategorieId);
      b.id = einfuegen(c, "INSERT INTO haushalt_budget (kategorie_id,betrag,jahr) VALUES (?,?,?)", b.kategorieId, b.betrag, b.jahr ? 1 : 0);
    });
  }

  public static void loeschen(Budget b) throws ApplicationException
  {
    aendern("DELETE FROM haushalt_budget WHERE id=?", b.id);
  }
}
