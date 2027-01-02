/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Posten;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich;
import de.stefaktiv.hibiscus.haushalt.rechnung.Abgleich.Status;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.formatter.DateFormatter;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.parts.CheckedSingleContextMenuItem;
import de.willuhn.jameica.gui.parts.Column;
import de.willuhn.jameica.gui.parts.ContextMenu;
import de.willuhn.jameica.gui.parts.TablePart;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;

/** Uebersicht der regelmaessigen Zahlungen. */
public class PostenListe extends AbstractView
{
  /** Eine Zeile der Tabelle. */
  public static class Zeile
  {
    final Posten p;
    final Abgleich.Ergebnis e;
    private final String kategorie;

    Zeile(Posten p, Abgleich.Ergebnis e) throws Exception
    {
      this.p = p;
      this.e = e;
      UmsatzTyp t = Zahlungen.kategorie(e.letzte);
      this.kategorie = t == null ? "" : t.getPath(" / ");
    }

    public String getBezeichnung()
    {
      return p.bezeichnung;
    }

    public String getRhythmus()
    {
      return Zahlungen.rhythmus(p.monate);
    }

    public Double getBetrag()
    {
      return p.betrag;
    }

    public Double getMonat()
    {
      return laeuft() ? p.jeMonat() : null;
    }

    public Double getJahr()
    {
      return laeuft() ? p.jeMonat() * 12 : null;
    }

    public Date getLetzte()
    {
      return e.letzte == null ? null : Hilfe.date(e.letzte.datum);
    }

    public Date getNaechste()
    {
      return laeuft() ? Hilfe.date(e.naechste) : null;
    }

    public String getKategorie()
    {
      return kategorie;
    }

    public String getStatus()
    {
      return text(e);
    }

    boolean laeuft()
    {
      return e.status != Status.BEENDET && e.status != Status.AUSGEBLIEBEN;
    }
  }

  static String text(Abgleich.Ergebnis e)
  {
    if (e.status == Status.BETRAG)
      return e.status + ": zuletzt " + Hilfe.euro(e.letzte.betrag);
    if (e.fehltSeit != null)
      return e.status + (e.status == Status.VERALTET ? "" : " seit " + e.fehltSeit.format(Hilfe.DATUM));
    return e.status.toString();
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Regelmäßige Zahlungen");
    Zahlungen daten = new Zahlungen();
    int offen = daten.vorschlaege().size();

    List<Zeile> zeilen = new ArrayList<>();
    for (Posten p : daten.sichtbare())
      zeilen.add(new Zeile(p, daten.abgleich.ergebnis(p)));
    // Was Aufmerksamkeit braucht, steht oben
    zeilen.sort(Comparator.comparingInt((Zeile z) -> rang(z.e.status)).thenComparingDouble(z -> z.p.jeMonat()));

    SimpleContainer c = new SimpleContainer(getParent());
    if (zeilen.isEmpty())
      c.addText(offen > 0 ? "Noch nichts erfasst. In deinen Umsätzen habe ich " + anzahl(offen) + " gefunden. Klicke auf „Vorschläge ansehen“."
          : "Noch nichts erfasst. Lege eine Zahlung neu an oder klicke in der Umsatzliste mit der rechten Maustaste auf einen Umsatz.", true);
    else
      summen(c, zeilen, daten.heute);

    TablePart t = new TablePart(zeilen, x -> {
      if (x instanceof Zeile)
        GUI.startView(PostenDetail.class, ((Zeile) x).p);
    });
    t.addColumn("Bezeichnung", "bezeichnung");
    t.addColumn("Status", "status");
    t.addColumn("Rhythmus", "rhythmus");
    t.addColumn("Betrag", "betrag", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Im Monat", "monat", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Im Jahr", "jahr", Hilfe.EURO, false, Column.ALIGN_RIGHT);
    t.addColumn("Zuletzt", "letzte", new DateFormatter());
    t.addColumn("Nächste", "naechste", new DateFormatter());
    t.addColumn("Kategorie", "kategorie");
    t.setMulti(false);
    t.setFormatter(i -> {
      if (i == null || !(i.getData() instanceof Zeile))
        return;
      Status s = ((Zeile) i.getData()).e.status;
      Hilfe.faerben(i, s == Status.UEBERFAELLIG || s == Status.BETRAG || s == Status.AUSGEBLIEBEN, s == Status.BEENDET);
    });

    ContextMenu m = new ContextMenu();
    m.addItem(new CheckedSingleContextMenuItem("Öffnen", x -> GUI.startView(PostenDetail.class, ((Zeile) x).p), "document-open.png"));
    m.addItem(new CheckedSingleContextMenuItem("Neuen Betrag übernehmen", x -> Hilfe.ausfuehren(() -> {
      betragUebernehmen(((Zeile) x).e);
      GUI.startView(PostenListe.class, null);
    }), "emblem-default.png")
    {
      @Override
      public boolean isEnabledFor(Object o)
      {
        return super.isEnabledFor(o) && o instanceof Zeile && ((Zeile) o).e.status == Status.BETRAG;
      }
    });
    m.addItem(new CheckedSingleContextMenuItem("Löschen...", x -> Hilfe.ausfuehren(() -> loeschen(((Zeile) x).p)), "user-trash-full.png"));
    t.setContextMenu(m);
    t.paint(getParent());

    ButtonArea b = new ButtonArea();
    b.addButton("Neue Zahlung", x -> GUI.startView(PostenDetail.class, null), null, false, "document-new.png");
    b.addButton("Vorschläge ansehen" + (offen > 0 ? " (" + offen + ")" : ""), x -> GUI.startView(PostenVorschlaege.class, null), null, true,
        "system-search.png");
    b.paint(getParent());
  }

  private static String anzahl(int n)
  {
    return n == 1 ? "eine regelmäßige Zahlung" : n + " regelmäßige Zahlungen";
  }

  private static int rang(Status s)
  {
    return s == Status.UEBERFAELLIG ? 0 : s == Status.BETRAG ? 1 : s == Status.AUSGEBLIEBEN ? 2 : s == Status.BEENDET ? 4 : 3;
  }

  private static void summen(SimpleContainer c, List<Zeile> zeilen, LocalDate heute)
  {
    double aus = 0;
    double ein = 0;
    double offenAus = 0;
    double offenEin = 0;
    LocalDate ende = heute.withDayOfMonth(heute.lengthOfMonth());
    for (Zeile z : zeilen)
    {
      double offen = z.e.offen(heute, ende);
      if (z.p.betrag < 0)
      {
        aus -= z.laeuft() ? z.p.jeMonat() : 0;
        offenAus -= offen;
      }
      else
      {
        ein += z.laeuft() ? z.p.jeMonat() : 0;
        offenEin += offen;
      }
    }
    c.addText("Regelmäßige Ausgaben: " + Hilfe.euro(aus) + " im Monat, " + Hilfe.euro(aus * 12) + " im Jahr."
        + (ein > 0 ? "   Regelmäßige Einnahmen: " + Hilfe.euro(ein) + " im Monat." : "") + "\nBis Monatsende noch erwartet: "
        + Hilfe.euro(offenAus) + " Ausgaben" + (offenEin > 0 ? " und " + Hilfe.euro(offenEin) + " Einnahmen" : "") + ".", true);
  }

  static void betragUebernehmen(Abgleich.Ergebnis e) throws Exception
  {
    e.posten.betrag = e.letzte.betrag;
    Datenbank.speichernPosten(List.of(e.posten));
    Hilfe.meldung("Neuer Betrag übernommen");
  }

  static void loeschen(Posten p) throws Exception
  {
    if (!Hilfe.fragen("Regelmäßige Zahlung „" + p.bezeichnung + "“ löschen? Die Umsätze bleiben erhalten."))
      return;
    Datenbank.loeschen(p);
    Hilfe.meldung("Regelmäßige Zahlung gelöscht");
    GUI.startView(PostenListe.class, null);
  }
}
