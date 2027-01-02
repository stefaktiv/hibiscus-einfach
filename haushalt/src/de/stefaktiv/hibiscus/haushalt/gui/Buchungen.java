/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.BusyIndicator;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.swt.widgets.TreeItem;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Splitkategorie;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.stefaktiv.hibiscus.haushalt.daten.Verknuepfungen;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbund.Paar;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verlauf.Zeitraum;
import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.Color;
import de.willuhn.jameica.gui.util.Font;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.action.AuslandsUeberweisungNew;
import de.willuhn.jameica.hbci.gui.action.KontoFetchUmsaetze;
import de.willuhn.jameica.hbci.gui.action.UmsatzAssign;
import de.willuhn.jameica.hbci.gui.action.UmsatzDetail;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.gui.menus.UmsatzList;
import de.willuhn.jameica.hbci.messaging.ObjectMessage;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.rmi.UmsatzTyp;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.hbci.server.UmsatzTypUtil;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/** Umsaetze eines Kontos oder aller Konten. Aufgeteilte und verknuepfte lassen sich aufklappen. */
public class Buchungen extends AbstractView
{
  private static final String[] SPALTEN = { "Wertstellung", "Empfänger/Auftraggeber", "Verwendungszweck", "Kategorie", "Betrag", "Stand" };
  private static final int[] BREITEN = { 115, 220, 200, 190, 100, 105 };
  private static final int ZWECK = 2;
  private static final String[] EINTRAEGE = { "Alle Einträge", "Ohne Kategorie", "Splitbuchungen", "Verknüpfte Zahlungen" };
  private static final String ZEITRAUM = "buchungen.zeitraum";

  /** Was eingestellt ist. Jameica gibt es beim Zurueckkommen aus den Details wieder mit. */
  private static class Wahl
  {
    Konto konto;
    int eintraege;
    String suche = "";
    Set<Integer> markiert = new HashSet<>();
  }

  private Wahl w = new Wahl();
  private final MessageConsumer aenderung = new Aenderung();
  private final List<Konto> konten = new ArrayList<>();
  private final Runnable neuLaden = () -> WisoAnsicht.starten(x -> Hilfe.ausfuehren(this::laden));
  private final Runnable filtern = () -> WisoAnsicht.starten(x -> Hilfe.ausfuehren(this::zeigen));

  private Combo konto;
  private Combo zeitraum;
  private Combo eintraege;
  private Text suche;
  private Tree baum;
  private Label summe;
  private final Menue menue = new Menue();

  private List<Buchung> alle = new ArrayList<>();
  private List<Buchung> sichtbar = new ArrayList<>();
  private Map<Integer, List<Teil>> teile = new HashMap<>();
  private Map<String, String> namen = new HashMap<>();
  private Verknuepfungen verbund;
  private final Map<Integer, String> kontonamen = new HashMap<>();
  /** Kategorien, die Hibiscus nur ueber einen Suchbegriff zuordnet. Das kostet je Umsatz Zeit. */
  private final Map<Integer, String> gesucht = new HashMap<>();
  private boolean muster;
  private int spalte;
  private boolean aufwaerts;

  /** @param k Konto oder null fuer alle. */
  static void oeffnen(Konto k)
  {
    Wahl w = new Wahl();
    w.konto = k;
    GUI.startView(Buchungen.class, w);
  }

  @Override
  public void bind() throws Exception
  {
    if (getCurrentObject() instanceof Wahl)
      w = (Wahl) getCurrentObject();
    Konto k = w.konto;
    for (List<Konto> block : Startseite.bloecke().values())
      konten.addAll(block);
    // Ein deaktiviertes Konto fehlt in den Bloecken, laesst sich aber trotzdem oeffnen
    int nr = 0;
    for (int i = 0; k != null && i < konten.size(); i++)
      if (konten.get(i).getID().equals(k.getID()))
        nr = i + 1;
    if (k != null && nr == 0)
    {
      konten.add(k);
      nr = konten.size();
    }

    ButtonArea b = new ButtonArea();
    b.addButton("Neue Überweisung...", x -> new AuslandsUeberweisungNew().handleAction(gewaehlt()), null, false, "ueberweisung.png");
    b.addButton("Kategorie zuweisen...", x -> Hilfe.ausfuehren(this::zuweisen), null, false, "x-office-spreadsheet.png");
    b.addButton("Aufsplitten...", x -> Hilfe.ausfuehren(() -> Aufteilen.oeffnen(einer())), null, false, "edit-copy.png");
    b.addButton("Details...", x -> Hilfe.ausfuehren(() -> new UmsatzDetail().handleAction(einer())), null, false, "document-open.png");
    b.addButton("Umsätze abrufen...", x -> new KontoFetchUmsaetze().handleAction(gewaehlt()), null, false, "mail-send-receive.png");
    b.paint(getParent());

    Composite f = new Composite(getParent(), SWT.NONE);
    f.setLayout(new GridLayout(4, false));
    f.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    konto = new Combo(f, SWT.READ_ONLY);
    konto.add("Alle Konten");
    for (Konto x : konten)
      konto.add(Startseite.name(x));
    konto.select(nr);
    zeitraum = new Combo(f, SWT.READ_ONLY);
    for (Zeitraum z : Zeitraum.values())
      zeitraum.add(z.text);
    zeitraum.select(Zeitraum.von(WisoAnsicht.EINSTELLUNGEN.getString(ZEITRAUM, null)).ordinal());
    eintraege = new Combo(f, SWT.READ_ONLY);
    eintraege.setItems(EINTRAEGE);
    eintraege.select(w.eintraege);
    suche = new Text(f, SWT.BORDER | SWT.SEARCH | SWT.ICON_CANCEL);
    suche.setMessage("Suchen in Name, Zweck, Kategorie, Betrag");
    suche.setText(w.suche);
    suche.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    baum = new Tree(getParent(), SWT.VIRTUAL | SWT.BORDER | SWT.FULL_SELECTION | SWT.MULTI);
    baum.setLayoutData(new GridData(GridData.FILL_BOTH));
    baum.setHeaderVisible(true);
    baum.setLinesVisible(true);
    for (int i = 0; i < SPALTEN.length; i++)
    {
      int n = i;
      TreeColumn c = new TreeColumn(baum, i > 3 ? SWT.RIGHT : SWT.LEFT);
      c.setText(SPALTEN[i]);
      c.setWidth(WisoAnsicht.EINSTELLUNGEN.getInt("buchungen.breite." + i, BREITEN[i]));
      c.addListener(SWT.Selection, e -> sortieren(n));
      c.addListener(SWT.Resize, e -> strecken());
      if (i != ZWECK)
        c.addListener(SWT.Resize, e -> WisoAnsicht.EINSTELLUNGEN.setAttribute("buchungen.breite." + n, c.getWidth()));
    }
    baum.addListener(SWT.Resize, e -> strecken());
    baum.setSortColumn(baum.getColumn(0));
    baum.setSortDirection(SWT.DOWN);
    baum.addListener(SWT.SetData, this::fuellen);
    baum.addListener(SWT.Selection, e -> {
      w.markiert.clear();
      for (Buchung x : markiert())
        w.markiert.add(x.id);
    });
    baum.addListener(SWT.DefaultSelection, e -> WisoAnsicht.starten(x -> Hilfe.ausfuehren(() -> new UmsatzDetail().handleAction(einer()))));
    menue.paint(baum);
    baum.getMenu().addListener(SWT.Show, e -> menue.fuer(umsaetze()));
    summe = new Label(getParent(), SWT.RIGHT);
    summe.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    konto.addListener(SWT.Selection, e -> neuLaden.run());
    zeitraum.addListener(SWT.Selection, e -> {
      WisoAnsicht.EINSTELLUNGEN.setAttribute(ZEITRAUM, Zeitraum.values()[zeitraum.getSelectionIndex()].name());
      neuLaden.run();
    });
    eintraege.addListener(SWT.Selection, e -> filtern.run());
    suche.addListener(SWT.Modify, e -> GUI.getDisplay().timerExec(300, filtern));
    laden();
    Application.getMessagingFactory().registerMessageConsumer(aenderung);
  }

  @Override
  public void unbind()
  {
    Application.getMessagingFactory().unRegisterMessageConsumer(aenderung);
    GUI.getDisplay().timerExec(-1, filtern);
    GUI.getDisplay().timerExec(-1, neuLaden);
  }

  /** Der Verwendungszweck bekommt den Platz, den die anderen Spalten uebrig lassen. */
  private void strecken()
  {
    if (baum.getColumnCount() < SPALTEN.length || baum.getClientArea().width <= 0)
      return;
    int rest = baum.getClientArea().width - 4;
    for (TreeColumn c : baum.getColumns())
      rest -= c == baum.getColumn(ZWECK) ? 0 : c.getWidth();
    if (baum.getColumn(ZWECK).getWidth() != Math.max(120, rest))
      baum.getColumn(ZWECK).setWidth(Math.max(120, rest));
  }

  private Konto gewaehlt()
  {
    int i = konto.getSelectionIndex();
    return i <= 0 ? null : konten.get(i - 1);
  }

  private void laden() throws Exception
  {
    if (baum.isDisposed())
      return;
    Konto k = gewaehlt();
    w.konto = k;
    GUI.getView().setTitle("Buchungen: " + (k == null ? "alle Konten" : Startseite.name(k)));
    Zeitraum z = Zeitraum.values()[zeitraum.getSelectionIndex()];
    LocalDate heute = LocalDate.now();
    LocalDate von = z.von(heute);
    LocalDate bis = z.bis(heute);
    alle = Datenbank.buchungsliste(k == null ? null : Integer.valueOf(k.getID()), von == null ? LocalDate.of(1900, 1, 1) : von);
    if (bis != null)
      alle.removeIf(b -> b.valuta.isAfter(bis));
    teile = Datenbank.teile();
    verbund = Verknuepfungen.lesen();
    kontonamen.clear();
    for (Konto x : KontoUtil.getKonten(KontoFilter.ALL))
      kontonamen.put(Integer.valueOf(x.getID()), Startseite.name(x));
    namen = Aufteilen.namen();
    gesucht.clear();
    muster = false;
    DBIterator<UmsatzTyp> i = UmsatzTypUtil.getAll();
    while (i.hasNext())
    {
      String p = i.next().getPattern();
      muster |= p != null && !p.isBlank();
    }
    zeigen();
  }

  private void zeigen() throws Exception
  {
    if (baum.isDisposed())
      return;
    w.eintraege = eintraege.getSelectionIndex();
    w.suche = suche.getText();
    BusyIndicator.showWhile(GUI.getDisplay(), () -> {
      String s = suche.getText().trim().toLowerCase(Locale.GERMANY);
      int art = eintraege.getSelectionIndex();
      sichtbar = new ArrayList<>();
      double ein = 0;
      double aus = 0;
      int doppelt = 0;
      for (Buchung b : alle)
      {
        List<Teil> t = teile.get(b.id);
        if (art == 2 && t == null || art == 3 && !verbund.paare.containsKey(b.id) && !verbund.abrechnungen.containsKey(b.id) || art == 1 && !ohneKategorie(b, t) || !s.isEmpty() && !passt(b, t, s))
          continue;
        sichtbar.add(b);
        // Ueber alle Konten zaehlt eine verknuepfte Zahlung nur einmal
        if (w.konto == null && verbund.still.contains(b.id))
        {
          doppelt++;
          continue;
        }
        if (b.betrag > 0)
          ein += b.betrag;
        else
          aus += b.betrag;
      }
      ordnen();
      summe.setText(sichtbar.size() + (sichtbar.size() == 1 ? " Buchung" : " Buchungen") + "     Einnahmen " + Hilfe.euro(ein) + "     Ausgaben " + Hilfe.euro(aus)
          + "     Summe " + Hilfe.euro(ein + aus) + (doppelt == 0 ? "" : "     (ohne " + doppelt + " verknüpfte, die schon auf einem anderen Konto zählen)"));
    });
  }

  private boolean ohneKategorie(Buchung b, List<Teil> t)
  {
    return t == null || abrechnung(b) ? kategorie(b).isEmpty() : t.stream().anyMatch(x -> !namen.containsKey(x.kategorieId));
  }

  private boolean passt(Buchung b, List<Teil> t, String s)
  {
    String x = b.name + "\n" + b.zweck + "\n" + Hilfe.leer(b.notiz) + "\n" + Hilfe.euro(b.betrag) + "\n" + kategorie(b);
    if (t != null)
      for (Teil y : t)
        x += "\n" + namen.get(y.kategorieId) + "\n" + Hilfe.leer(y.notiz) + "\n" + Hilfe.euro(y.cent / 100.0);
    for (Buchung y : andere(b))
      x += "\n" + y.name + "\n" + y.zweck;
    return x.toLowerCase(Locale.GERMANY).contains(s);
  }

  /** Die Umsaetze auf dem anderen Konto, die dieselbe Zahlung sind. */
  private List<Buchung> andere(Buchung b)
  {
    Paar x = verbund.paare.get(b.id);
    List<Buchung> l = x == null ? new ArrayList<>() : Verknuepfungen.alle(x);
    Paar k = verbund.abrechnungen.get(b.id);
    if (k != null && k.abbuchung.id == b.id)
      l.addAll(Verknuepfungen.alle(k));
    else if (k != null)
      l.add(k.abbuchung);
    l.removeIf(y -> y.id == b.id);
    return l;
  }

  /** Sammelabbuchung einer Karte. Es zaehlen ihre einzelnen Umsaetze. */
  private boolean abrechnung(Buchung b)
  {
    return verbund.abrechnungen.containsKey(b.id) && verbund.abrechnungen.get(b.id).abbuchung.id == b.id;
  }

  private String kategorie(Buchung b)
  {
    if (abrechnung(b))
      return "Kartenabrechnung";
    if (teile.containsKey(b.id))
      return Splitkategorie.NAME;
    if (b.kategorieId != null)
      return namen.getOrDefault(b.kategorieId, "");
    if (!muster)
      return "";
    return gesucht.computeIfAbsent(b.id, id -> {
      try
      {
        UmsatzTyp t = umsatz(b).getUmsatzTyp();
        return t == null ? "" : namen.getOrDefault(t.getID(), "");
      }
      catch (Exception e)
      {
        Logger.error("Haushalt: Kategorie nicht lesbar", e);
        return "";
      }
    });
  }

  private void sortieren(int nr)
  {
    aufwaerts = nr == spalte ? !aufwaerts : nr > 0;
    spalte = nr;
    baum.setSortColumn(baum.getColumn(nr));
    baum.setSortDirection(aufwaerts ? SWT.UP : SWT.DOWN);
    BusyIndicator.showWhile(GUI.getDisplay(), this::ordnen);
  }

  private void ordnen()
  {
    // Die Datenbank liefert den aeltesten zuerst
    Comparator<Buchung> c = Comparator.comparing(b -> b.valuta);
    if (spalte == 1)
      c = Comparator.comparing(b -> b.name, String.CASE_INSENSITIVE_ORDER);
    else if (spalte == 2)
      c = Comparator.comparing(b -> b.zweck, String.CASE_INSENSITIVE_ORDER);
    else if (spalte == 3)
      c = Comparator.comparing(this::kategorie, String.CASE_INSENSITIVE_ORDER);
    else if (spalte == 4)
      c = Comparator.comparingDouble(b -> b.betrag);
    else if (spalte == 5)
      c = Comparator.comparingDouble(b -> b.saldo);
    c = c.thenComparing(b -> b.valuta).thenComparingInt(b -> b.id);
    sichtbar.sort(aufwaerts ? c : Collections.reverseOrder(c));
    baum.setRedraw(false);
    baum.removeAll();
    baum.setItemCount(sichtbar.size());
    List<TreeItem> auswahl = new ArrayList<>();
    for (int i = 0; i < sichtbar.size() && auswahl.size() < w.markiert.size(); i++)
      if (w.markiert.contains(sichtbar.get(i).id))
        auswahl.add(baum.getItem(i));
    if (!auswahl.isEmpty())
      baum.setSelection(auswahl.toArray(new TreeItem[0]));
    baum.setRedraw(true);
  }

  private void fuellen(Event e)
  {
    TreeItem i = (TreeItem) e.item;
    TreeItem oben = i.getParentItem();
    if (oben != null)
    {
      Buchung ganz = (Buchung) oben.getData();
      List<Teil> l = teile.getOrDefault(ganz.id, List.of());
      if (e.index >= l.size())
      {
        Buchung x = andere(ganz).get(e.index - l.size());
        i.setData(x);
        i.setText(new String[] { Hilfe.DATUM.format(x.datum), x.name, kontonamen.getOrDefault(x.kontoId, "") + ": " + x.zweck,
            verbund.still.contains(x.id) ? "zählt nicht mit" : teile.containsKey(x.id) ? Splitkategorie.NAME : namen.getOrDefault(x.kategorieId, "(ohne Kategorie)"), Hilfe.euro(x.betrag), "" });
        i.setForeground(Color.COMMENT.getSWTColor());
        return;
      }
      Teil t = l.get(e.index);
      i.setData(oben.getData());
      i.setText(new String[] { "", "", Hilfe.leer(t.notiz), namen.getOrDefault(t.kategorieId, "(ohne Kategorie)"), Hilfe.euro(t.cent / 100.0), "" });
      i.setForeground(Color.COMMENT.getSWTColor());
      return;
    }
    Buchung b = sichtbar.get(e.index);
    i.setData(b);
    i.setText(new String[] { Hilfe.DATUM.format(b.valuta), b.name, b.zweck, kategorie(b), Hilfe.euro(b.betrag), b.vorgemerkt ? "vorgemerkt" : Hilfe.euro(b.saldo) });
    if (b.betrag < 0)
      i.setForeground(4, Color.ERROR.getSWTColor());
    if (b.vorgemerkt)
    {
      i.setForeground(Color.COMMENT.getSWTColor());
      i.setFont(Font.ITALIC.getSWTFont());
    }
    int unten = teile.getOrDefault(b.id, List.of()).size() + andere(b).size();
    if (unten > 0)
      i.setItemCount(unten);
  }

  private static Umsatz umsatz(Buchung b) throws Exception
  {
    return (Umsatz) Settings.getDBService().createObject(Umsatz.class, String.valueOf(b.id));
  }

  /** Die markierten Buchungen. Ein markierter Teil steht fuer seine Buchung, ein verknuepfter Umsatz fuer sich selbst. */
  private List<Buchung> markiert()
  {
    List<Buchung> l = new ArrayList<>();
    for (TreeItem i : baum.getSelection())
      if (i.getData() != null && !l.contains(i.getData()))
        l.add((Buchung) i.getData());
    return l;
  }

  private Object umsaetze()
  {
    try
    {
      List<Umsatz> l = new ArrayList<>();
      for (Buchung b : markiert())
        l.add(umsatz(b));
      return l.isEmpty() ? null : l.size() == 1 ? l.get(0) : l.toArray(new Umsatz[0]);
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Umsatz nicht lesbar", e);
      return null;
    }
  }

  private Umsatz einer() throws Exception
  {
    List<Buchung> l = markiert();
    if (l.size() != 1)
      throw new ApplicationException("Bitte genau eine Buchung markieren.");
    return umsatz(l.get(0));
  }

  private void zuweisen() throws Exception
  {
    List<Buchung> l = markiert();
    if (l.isEmpty())
      throw new ApplicationException("Bitte mindestens eine Buchung markieren.");
    for (Buchung b : l)
      if (abrechnung(b))
        throw new ApplicationException("Hier zählen die einzelnen Kartenumsätze. Klappe die Abbuchung auf und gib ihnen eine Kategorie.");
      else if (teile.containsKey(b.id))
        throw new ApplicationException("Bei einer Splitbuchung haben die Teile eigene Kategorien. Ändern kannst du sie mit „Aufsplitten“.");
      else if (b.vorgemerkt)
        throw new ApplicationException("Vorgemerkte Buchungen können noch keine Kategorie bekommen.");
    List<Umsatz> u = new ArrayList<>();
    for (Buchung b : l)
      u.add(umsatz(b));
    new UmsatzAssign().handleAction(u.toArray(new Umsatz[0]));
  }

  /** Das Kontextmenue von Hibiscus mit allen Erweiterungen. */
  private static class Menue extends UmsatzList
  {
    void fuer(Object o)
    {
      setCurrentObject(o);
    }

    @Override
    public String getExtendableID()
    {
      return UmsatzList.class.getName();
    }
  }

  /** Laedt neu, wenn Umsaetze dazukommen, sich aendern oder verschwinden. Viele Meldungen auf einmal nur einmal. */
  private class Aenderung implements MessageConsumer
  {
    @Override
    public Class<?>[] getExpectedMessageTypes()
    {
      return new Class[] { ObjectMessage.class };
    }

    @Override
    public boolean autoRegister()
    {
      return false;
    }

    @Override
    public void handleMessage(Message m)
    {
      if (((ObjectMessage) m).getObject() instanceof Umsatz)
        GUI.getDisplay().asyncExec(() -> {
          if (!baum.isDisposed())
            GUI.getDisplay().timerExec(500, neuLaden);
        });
    }
  }
}
