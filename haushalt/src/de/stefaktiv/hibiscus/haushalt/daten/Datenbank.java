/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.daten;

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

import de.stefaktiv.hibiscus.haushalt.rechnung.Partner;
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
      + " betrag DECIMAL(12,2) NOT NULL, jahr INT NOT NULL, CONSTRAINT uk_haushalt_budget UNIQUE (kategorie_id))" };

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

  private static boolean vorhanden(Statement s)
  {
    // Die zuletzt angelegte Tabelle genuegt als Kennzeichen
    try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM haushalt_budget"))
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
        p.setObject(i + 1, werte[i]);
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
        + "mandateid,creditorid FROM umsatz WHERE datum>=? ORDER BY datum,id", rs -> {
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
        + "endtoendid,umsatztyp_id FROM umsatz WHERE konto_id=? ORDER BY datum,id", rs -> {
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
          b.kategorieFest = rs.getString("umsatztyp_id") != null;
          return b;
        }, kontoId);
    l.removeIf(b -> b == null);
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

  /** IBANs der eigenen Konten in der Schreibweise von Partner.eng(). */
  public static Set<String> eigeneIbans() throws ApplicationException
  {
    return new HashSet<>(liste("SELECT iban FROM konto WHERE iban IS NOT NULL AND iban<>''", rs -> Partner.eng(rs.getString(1))));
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
