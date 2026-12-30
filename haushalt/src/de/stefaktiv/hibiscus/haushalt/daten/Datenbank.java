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
import java.util.ArrayList;
import java.util.List;

import de.willuhn.jameica.hbci.HBCI;
import de.willuhn.jameica.hbci.rmi.DBSupport;
import de.willuhn.jameica.hbci.server.HBCIDBServiceImpl;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Zugriff auf die eigenen Tabellen. Sie liegen in der Datenbank von Hibiscus (H2 oder MariaDB)
 * und beginnen alle mit "haushalt_". Tabellen von Hibiscus werden nie veraendert.
 */
public final class Datenbank
{
  /** Tabellen der ersten Version. Laeuft mit H2 und MariaDB/MySQL. */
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
      + " CONSTRAINT fk_haushalt_tarif FOREIGN KEY (zaehler_id) REFERENCES haushalt_zaehler (id) ON DELETE CASCADE)" };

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
    try (ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM haushalt_tarif"))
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
}
