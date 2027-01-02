/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.stefaktiv.hibiscus.haushalt.daten.Regel;
import de.stefaktiv.hibiscus.haushalt.daten.Splitkategorie;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.DecimalInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.Color;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.hbci.gui.input.UmsatzTypInput;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.hbci.server.UmsatzTypUtil;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil;
import de.willuhn.util.ApplicationException;

/**
 * Teilt einen Umsatz auf mehrere Kategorien auf. Der Umsatz selbst bleibt unveraendert, weil Hibiscus ihn sonst beim
 * naechsten Abruf nicht wiedererkennt und doppelt anlegt.
 */
public class Aufteilen extends AbstractView
{
  /** Umsatz mit den Teilen, die noch nicht gespeichert sind. */
  static class Stand
  {
    Umsatz umsatz;
    long cent;
    List<Teil> teile;
    /** Teil im Formular oder null fuer einen neuen. */
    Teil bearbeiten;
    boolean gespeichert;
    Wiederholungen.Vorlage vorlage;
    boolean geaendert;

    long rest()
    {
      return cent - teile.stream().mapToLong(t -> t.cent).sum();
    }
  }

  /** Zeile der Tabelle. */
  public static class Zeile
  {
    final Teil t;
    private final String kategorie;

    Zeile(Teil t, String kategorie)
    {
      this.t = t;
      this.kategorie = kategorie;
    }

    public String getKategorie()
    {
      return kategorie;
    }

    public Double getBetrag()
    {
      return t.cent / 100.0;
    }

    public String getNotiz()
    {
      return t.notiz;
    }
  }

  private Stand s;

  static void oeffnen(Umsatz u) throws Exception
  {
    Stand s = new Stand();
    s.umsatz = u;
    s.cent = Math.round(u.getBetrag() * 100);
    if (s.cent == 0)
      throw new ApplicationException("Ein Umsatz über 0 Euro lässt sich nicht aufteilen.");
    s.teile = Datenbank.teile(Integer.parseInt(u.getID()));
    s.gespeichert = !s.teile.isEmpty();
    s.vorlage = Wiederholungen.vorlage(u);
    GUI.startView(Aufteilen.class, s);
  }

  /** Pfad je Kategorie-ID. */
  static Map<String, String> namen() throws Exception
  {
    Map<String, String> m = new HashMap<>();
    DBIterator<UmsatzTyp> i = UmsatzTypUtil.getAll();
    while (i.hasNext())
    {
      UmsatzTyp t = i.next();
      m.put(t.getID(), t.getPath(" / "));
    }
    return m;
  }

  static UmsatzTyp kategorie(String id) throws Exception
  {
    DBIterator<UmsatzTyp> i = UmsatzTypUtil.getAll();
    while (i.hasNext())
    {
      UmsatzTyp t = i.next();
      if (t.getID().equals(id))
        return t;
    }
    return null;
  }

  static String text(List<Teil> l, Map<String, String> namen)
  {
    List<String> x = new ArrayList<>();
    for (Teil t : l)
      x.add(namen.getOrDefault(t.kategorieId, "(ohne Kategorie)") + " " + Hilfe.euro(t.cent / 100.0));
    return String.join(", ", x);
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Umsatz auf Kategorien aufteilen");
    if (!(getCurrentObject() instanceof Stand))
      throw new ApplicationException("Bitte einen Umsatz in der Umsatzliste auswählen.");
    s = (Stand) getCurrentObject();

    SimpleContainer c = new SimpleContainer(getParent());
    String zweck = VerwendungszweckUtil.toString(s.umsatz, " ");
    c.addText(Hilfe.DATUM.format(new java.sql.Date(s.umsatz.getDatum().getTime()).toLocalDate()) + "   "
        + Hilfe.leer(s.umsatz.getGegenkontoName()) + "   " + Hilfe.euro(s.cent / 100.0) + "\n"
        + (zweck.length() > 200 ? zweck.substring(0, 200) + " ..." : zweck), true);
    long rest = s.rest();
    if (s.teile.isEmpty())
      c.addText("Noch nicht aufgeteilt. Trage unten den ersten Teil ein.", true);
    else if (rest != 0)
      c.addText("Noch zu verteilen: " + Hilfe.euro(rest / 100.0), true, Color.ERROR);
    else
      c.addText("Der Betrag ist vollständig aufgeteilt." + (s.geaendert ? " Jetzt noch speichern." : ""), true);

    Map<String, String> namen = namen();
    List<Zeile> zeilen = new ArrayList<>();
    for (Teil t : s.teile)
      zeilen.add(new Zeile(t, namen.getOrDefault(t.kategorieId, "(ohne Kategorie)")));
    TablePart t = new TablePart(zeilen, x -> Hilfe.ausfuehren(() -> bearbeiten((Zeile) x)));
    t.addColumn("Kategorie", "kategorie");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Notiz", "notiz");
    t.setMulti(false);
    t.setSummary(false);
    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Bearbeiten...", x -> Hilfe.ausfuehren(() -> bearbeiten((Zeile) x)), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Entfernen", x -> Hilfe.ausfuehren(() -> {
      s.teile.remove(((Zeile) x).t);
      s.bearbeiten = null;
      s.geaendert = true;
      GUI.startView(Aufteilen.class, s);
    }), "user-trash-full.png"));
    t.setContextMenu(m);
    t.paint(getParent());

    eingabe(new SimpleContainer(getParent()));
    boolean fertig = !s.teile.isEmpty() && rest == 0;
    ButtonArea b = new ButtonArea();
    if (s.gespeichert)
      b.addButton("Aufteilung aufheben...", x -> Hilfe.ausfuehren(this::aufheben), null, false, "edit-undo.png");
    if (s.gespeichert && !s.geaendert)
      b.addButton(s.vorlage.regel == null ? "Regel daraus machen..." : "Regel „" + s.vorlage.regel.bezeichnung + "“ anpassen...",
          x -> Hilfe.ausfuehren(this::regel), null, false, "document-new.png");
    if (s.teile.isEmpty() && s.vorlage.teile != null)
      b.addButton(s.vorlage.knopf, x -> Hilfe.ausfuehren(() -> {
        s.teile = s.vorlage.teile;
        s.geaendert = true;
        GUI.startView(Aufteilen.class, s);
      }), null, false, "edit-copy.png");
    b.addButton("Aufteilung speichern", x -> Hilfe.ausfuehren(this::speichern), null, fertig, "document-save.png");
    b.paint(getParent());
  }

  private void bearbeiten(Zeile z)
  {
    s.bearbeiten = z.t;
    GUI.startView(Aufteilen.class, s);
  }

  private void eingabe(SimpleContainer c) throws Exception
  {
    Teil alt = s.bearbeiten;
    c.addHeadline(alt == null ? "Teil hinzufügen" : "Teil ändern");
    UmsatzTypInput kat = new UmsatzTypInput(alt == null ? null : kategorie(alt.kategorieId), UmsatzTyp.TYP_EGAL);
    kat.setName("Kategorie");
    kat.setComment("");
    // Eingegeben wird ohne Vorzeichen. Minus steht fuer die Gegenrichtung, zum Beispiel Pfand beim Einkauf
    int richtung = s.cent < 0 ? -1 : 1;
    long vorschlag = alt != null ? alt.cent : s.rest();
    DecimalInput betrag = new DecimalInput(vorschlag == 0 ? Double.NaN : richtung * vorschlag / 100.0, Hilfe.format("0.00"));
    betrag.setName("Betrag");
    betrag.setComment(s.cent < 0 ? "Euro. Mit Minus für Pfand oder Rabatt" : "Euro. Mit Minus für einen Abzug");
    TextInput notiz = new TextInput(alt == null ? null : alt.notiz, 1000);
    notiz.setName("Notiz");
    c.addInput(kat);
    c.addInput(betrag);
    c.addInput(notiz);
    ButtonArea b = new ButtonArea();
    b.addButton(alt == null ? "Hinzufügen" : "Ändern", x -> Hilfe.ausfuehren(() -> {
      UmsatzTyp u = (UmsatzTyp) kat.getValue();
      long cent = Math.round(Hilfe.zahl(betrag) * 100) * richtung;
      if (cent == 0)
        throw new ApplicationException("Bitte einen Betrag eingeben.");
      if (u == null || u.getID() == null)
        throw new ApplicationException("Bitte eine Kategorie auswählen.");
      Teil t = new Teil(cent, u.getID(), Hilfe.text(notiz));
      if (alt == null)
        s.teile.add(t);
      else
        s.teile.set(s.teile.indexOf(alt), t);
      s.bearbeiten = null;
      s.geaendert = true;
      GUI.startView(Aufteilen.class, s);
    }), null, alt != null || s.rest() != 0, "list-add.png");
    c.addButtonArea(b);
  }

  private void speichern() throws Exception
  {
    if (s.teile.size() < 2)
      throw new ApplicationException("Bitte mindestens zwei Teile eintragen.");
    if (s.rest() != 0)
      throw new ApplicationException("Es sind noch " + Hilfe.euro(s.rest() / 100.0) + " zu verteilen.");
    Datenbank.aufteilen(Map.of(Integer.valueOf(s.umsatz.getID()), s.teile));
    Splitkategorie.abgleichen();
    Hilfe.meldung("Aufteilung gespeichert");
    zurueck();
  }

  /** Neue Regel aus dieser Aufteilung oder neue Betraege fuer die vorhandene. Gespeichert wird erst im Formular. */
  private void regel() throws Exception
  {
    Regel r = s.vorlage.regel;
    if (r == null)
    {
      Posten p = Zahlungen.muster(s.umsatz);
      r = new Regel();
      r.bezeichnung = p.bezeichnung;
      r.ab = p.faellig;
      // Das sicherste Merkmal genuegt. Namen schreiben Banken unterschiedlich
      if (p.glaeubiger != null && !p.glaeubiger.isBlank())
      {
        r.glaeubiger = p.glaeubiger;
        r.mandat = p.mandat;
      }
      else if (p.iban != null && !p.iban.isBlank())
        r.iban = p.iban;
      else
        r.name = p.name;
    }
    Teil rest = r.teile.stream().filter(t -> t.rest).findFirst().orElse(null);
    r.teile = new ArrayList<>(s.teile);
    if (rest != null)
    {
      // Der Teil fuer den Rest bleibt einer, auch wenn er hier einen Betrag hat
      r.teile.stream().filter(t -> java.util.Objects.equals(t.kategorieId, rest.kategorieId) && java.util.Objects.equals(t.notiz, rest.notiz)).findFirst()
          .ifPresent(r.teile::remove);
      r.teile.add(rest);
    }
    GUI.startView(RegelDetail.class, r);
  }

  private void aufheben() throws Exception
  {
    if (!Hilfe.fragen("Aufteilung aufheben? Der Umsatz selbst bleibt erhalten, und Regeln lassen ihn künftig in Ruhe."))
      return;
    Datenbank.nichtAufteilen(Integer.parseInt(s.umsatz.getID()));
    Splitkategorie.abgleichen();
    Hilfe.meldung("Aufteilung aufgehoben");
    zurueck();
  }

  /** Zeigt den gespeicherten Zustand. Die Umsatzliste erreicht man ueber die Navigation. */
  private void zurueck() throws Exception
  {
    oeffnen(s.umsatz);
  }
}
