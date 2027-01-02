/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;

import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.dialogs.TextDialog;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.Color;
import de.willuhn.jameica.gui.util.Font;
import de.willuhn.jameica.gui.util.SWTUtil;
import de.willuhn.jameica.hbci.gui.action.AuslandsUeberweisungNew;
import de.willuhn.jameica.hbci.gui.action.KontoFetchUmsaetze;
import de.willuhn.jameica.hbci.gui.action.KontoNew;
import de.willuhn.jameica.hbci.gui.action.Synchronize;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.gui.parts.SynchronizeList;
import de.willuhn.jameica.hbci.messaging.SaldoMessage;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.system.Application;
import de.willuhn.util.ApplicationException;

/** Startseite der WISO-Ansicht: alle Konten in Bloecken. Ein Block ist die Gruppe, die Hibiscus beim Konto speichert. */
public class Startseite extends AbstractView
{
  static final String OHNE = "Weitere Konten";
  private static final String FOLGE = "bloecke";

  private final MessageConsumer salden = new Salden();
  private Composite inhalt;
  private List<String> bloecke;

  /** Konten je Block in der Reihenfolge der Startseite. */
  static Map<String, List<Konto>> bloecke() throws Exception
  {
    Map<String, List<Konto>> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    for (Konto k : KontoUtil.getKonten(KontoFilter.ACTIVE))
      if (!Kontenwahl.ausgeblendet(k))
        m.computeIfAbsent(block(k), x -> new ArrayList<>()).add(k);
    Map<String, List<Konto>> l = new LinkedHashMap<>();
    for (String s : WisoAnsicht.EINSTELLUNGEN.getList(FOLGE, new String[0]))
      if (m.containsKey(s))
        l.put(s, m.remove(s));
    // Neue Bloecke nach dem Alphabet, Konten ohne Block zuletzt
    List<Konto> ohne = m.remove(OHNE);
    l.putAll(m);
    if (ohne != null)
      l.put(OHNE, ohne);
    return l;
  }

  /** Namen der Kontenbloecke und IDs der Verlaeufe, wie sie untereinander stehen. */
  private static List<String> reihenfolge(Collection<String> konten, Collection<String> verlaeufe)
  {
    List<String> da = new ArrayList<>(konten);
    da.addAll(verlaeufe);
    List<String> l = new ArrayList<>(Arrays.asList(WisoAnsicht.EINSTELLUNGEN.getList(FOLGE, new String[0])));
    l.retainAll(da);
    da.removeAll(l);
    l.addAll(da);
    return l;
  }

  private static String block(Konto k) throws Exception
  {
    return k.getKategorie() == null || k.getKategorie().isBlank() ? OHNE : k.getKategorie().trim();
  }

  static String name(Konto k) throws Exception
  {
    String s = Hilfe.leer(k.getBezeichnung()).trim();
    return s.isEmpty() ? Hilfe.leer(k.getKontonummer()) : s;
  }

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Übersicht");
    ButtonArea b = new ButtonArea();
    b.addButton("Alle Konten abrufen", x -> Hilfe.ausfuehren(() -> new Synchronize().handleAction(SynchronizeList.getActiveSyncs())), null, false,
        "mail-send-receive.png");
    b.addButton("Neue Überweisung...", new AuslandsUeberweisungNew(), null, false, "ueberweisung.png");
    b.addButton("Kontenblock hinzufügen...", x -> Hilfe.ausfuehren(() -> kontenblock(null)), null, false, "list-add.png");
    b.addButton("Saldenverlauf hinzufügen...", x -> Hilfe.ausfuehren(() -> verlaufBearbeiten(Saldoblock.neu())), null, false, "office-chart-area.png");
    b.addButton("Konten ausblenden...", x -> Hilfe.ausfuehren(() -> ausblenden(null)), null, false, "document-properties.png");
    if (!WisoAnsicht.aktiv())
      b.addButton("WISO-Ansicht einschalten", new WisoAnsichtOeffnen(), null, false, "office-chart-area.png");

    ScrolledComposite rahmen = new ScrolledComposite(getParent(), SWT.V_SCROLL);
    rahmen.setLayoutData(new GridData(GridData.FILL_BOTH));
    rahmen.setExpandHorizontal(true);
    rahmen.setExpandVertical(true);
    inhalt = new Composite(rahmen, SWT.NONE);
    inhalt.setLayout(new GridLayout(1, false));
    rahmen.setContent(inhalt);
    malen();
    b.paint(getParent());
    Application.getMessagingFactory().registerMessageConsumer(salden);
  }

  @Override
  public void unbind()
  {
    Application.getMessagingFactory().unRegisterMessageConsumer(salden);
  }

  private void malen() throws Exception
  {
    for (Control c : inhalt.getChildren())
      c.dispose();
    // Erst nach dem Klick, der vielleicht aus der Navigation selbst kommt
    GUI.getDisplay().asyncExec(() -> WisoAnsicht.starten(x -> Hilfe.ausfuehren(WisoAnsicht::auffrischen)));
    Map<String, List<Konto>> l = bloecke();
    double gesamt = 0;
    Map<String, Saldoblock> v = new LinkedHashMap<>();
    for (Saldoblock b : Saldoblock.alle())
      v.put(b.id, b);
    bloecke = new ArrayList<>(l.keySet());
    List<String> alle = reihenfolge(l.keySet(), v.keySet());
    for (String s : alle)
      if (v.containsKey(s))
        verlauf(v.get(s), alle);
      else
        gesamt += block(s, l.get(s), alle);
    Label t = text(inhalt, l.isEmpty() ? "Es gibt noch keine Konten." : "Gesamt: " + Hilfe.euro(gesamt), SWT.RIGHT);
    t.setFont(Font.H2.getSWTFont());
    t.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    List<Konto> weg = Kontenwahl.ausgeblendete();
    if (!weg.isEmpty())
    {
      double summe = 0;
      for (Konto k : weg)
        summe += k.getSaldo();
      text(inhalt, (weg.size() == 1 ? "Ausgeblendet ist 1 Konto mit " : "Ausgeblendet sind " + weg.size() + " Konten mit zusammen ") + Hilfe.euro(summe)
          + ". Das zählt im Gesamtbetrag nicht mit.", SWT.NONE).setForeground(Color.COMMENT.getSWTColor());
    }
    Label h = text(inhalt, "Ein Klick auf ein Konto zeigt seine Buchungen. Das Zahnrad rechts am Block stellt ihn ein.", SWT.NONE);
    h.setForeground(Color.COMMENT.getSWTColor());
    ((ScrolledComposite) inhalt.getParent()).setMinSize(0, inhalt.computeSize(SWT.DEFAULT, SWT.DEFAULT).y);
    inhalt.layout(true, true);
  }

  private double block(String name, List<Konto> konten, List<String> alle) throws Exception
  {
    Composite c = rahmen(name, m -> {
      if (!name.equals(OHNE))
      {
        eintrag(m, "Konten wählen...", x -> Hilfe.ausfuehren(() -> kontenblock(name)));
        eintrag(m, "Umbenennen...", x -> Hilfe.ausfuehren(() -> umbenennen(name, konten, alle)));
      }
      else
        eintrag(m, "Kontenblock hinzufügen...", x -> Hilfe.ausfuehren(() -> kontenblock(null)));
      ordnen(m, name, alle);
    });

    double summe = 0;
    for (Konto k : konten)
    {
      summe += k.getSaldo();
      zeile(c, k);
    }
    strich(c);
    Label s = text(c, "Summe", SWT.NONE);
    GridData d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 3;
    s.setLayoutData(d);
    Label w = text(c, Hilfe.euro(summe), SWT.RIGHT);
    w.setFont(Font.BOLD.getSWTFont());
    w.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END));
    return summe;
  }

  /** Legt einen Block an oder aendert, welche Konten dazugehoeren. */
  private void kontenblock(String name) throws Exception
  {
    List<Konto> alle = new ArrayList<>();
    List<String> da = new ArrayList<>();
    for (Map.Entry<String, List<Konto>> e : bloecke().entrySet())
      for (Konto k : e.getValue())
      {
        alle.add(k);
        if (e.getKey().equalsIgnoreCase(name == null ? "" : name))
          da.add(k.getID());
      }
    Kontenwahl w = new Kontenwahl(name == null ? "Kontenblock hinzufügen" : "Konten im Block „" + name + "“", alle, da);
    w.bloecke = true;
    w.fragen = name == null;
    w.hinweis = "Ein Konto steht immer in genau einem Block. Nicht angekreuzte Konten dieses Blocks kommen zu „" + OHNE + "“.";
    w.open();
    String ziel = name == null ? w.name : name;
    for (Konto k : alle)
    {
      boolean soll = w.ids.contains(k.getID());
      if (soll == ziel.equals(k.getKategorie()) || (!soll && !da.contains(k.getID())))
        continue;
      k.setKategorie(soll ? ziel : null);
      k.store();
    }
    malen();
  }

  /** @param dazu Konto, das schon angekreuzt sein soll, oder null. */
  private void ausblenden(Konto dazu) throws Exception
  {
    List<Konto> alle = new ArrayList<>();
    for (List<Konto> l : bloecke().values())
      alle.addAll(l);
    List<Konto> weg = Kontenwahl.ausgeblendete();
    List<String> da = new ArrayList<>();
    for (Konto k : weg)
      da.add(k.getID());
    if (dazu != null)
      da.add(dazu.getID());
    alle.addAll(weg);
    Kontenwahl w = new Kontenwahl("Konten ausblenden", alle, da);
    w.bloecke = true;
    w.leerErlaubt = true;
    w.haken = "Ausgeblendete Konten auch nicht mehr abrufen";
    w.hinweis = "Angekreuzte Konten verschwinden aus der WISO-Ansicht. In Hibiscus selbst bleiben sie mit allen Umsätzen erhalten.";
    w.open();
    Kontenwahl.ausblenden(alle, w.ids, w.gesetzt);
    malen();
  }

  private void verlauf(Saldoblock b, List<String> alle) throws Exception
  {
    Composite c = rahmen(b.name, m -> {
      eintrag(m, "Konten und Zeitraum wählen...", x -> Hilfe.ausfuehren(() -> verlaufBearbeiten(b)));
      ordnen(m, b.id, alle);
      eintrag(m, "Block entfernen", x -> Hilfe.ausfuehren(() -> {
        b.entfernen();
        malen();
      }));
    });
    b.malen(c);
  }

  private void verlaufBearbeiten(Saldoblock b) throws Exception
  {
    b.bearbeiten();
    b.speichern();
    malen();
  }

  /** Umrandete Flaeche mit Ueberschrift und Menue. */
  private Composite rahmen(String titel, Consumer<Menu> menue)
  {
    Composite c = new Composite(inhalt, SWT.BORDER);
    GridLayout g = new GridLayout(4, false);
    g.marginWidth = 8;
    g.horizontalSpacing = 12;
    c.setLayout(g);
    c.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    c.setBackground(GUI.getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
    c.setBackgroundMode(SWT.INHERIT_FORCE);

    Label kopf = text(c, titel, SWT.NONE);
    kopf.setFont(Font.H2.getSWTFont());
    GridData d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 3;
    kopf.setLayoutData(d);
    Menu m = new Menu(kopf);
    menue.accept(m);
    kopf.setMenu(m);
    Label rad = new Label(c, SWT.NONE);
    rad.setImage(SWTUtil.getImage("document-properties.png"));
    rad.setToolTipText("Block einstellen");
    rad.setCursor(GUI.getDisplay().getSystemCursor(SWT.CURSOR_HAND));
    rad.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END));
    rad.addListener(SWT.MouseUp, e -> m.setVisible(true));
    strich(c);
    return c;
  }

  private void ordnen(Menu m, String id, List<String> alle)
  {
    eintrag(m, "Nach oben", x -> Hilfe.ausfuehren(() -> schieben(id, alle, -1)));
    eintrag(m, "Nach unten", x -> Hilfe.ausfuehren(() -> schieben(id, alle, 1)));
  }

  private void zeile(Composite c, Konto k) throws Exception
  {
    boolean online = !k.hasFlag(Konto.FLAG_OFFLINE);
    Label bild = new Label(c, SWT.NONE);
    GridData d = new GridData();
    d.widthHint = 16;
    bild.setLayoutData(d);
    if (online)
    {
      bild.setImage(SWTUtil.getImage("view-refresh.png"));
      bild.setToolTipText("Konto abrufen");
      bild.setCursor(GUI.getDisplay().getSystemCursor(SWT.CURSOR_HAND));
      bild.addListener(SWT.MouseUp, e -> {
        if (e.button == 1)
          WisoAnsicht.starten(x -> new KontoFetchUmsaetze().handleAction(k));
      });
    }
    Label name = text(c, name(k), SWT.NONE);
    name.setForeground(Color.LINK.getSWTColor());
    name.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    Date stand = k.getSaldoDatum();
    Label datum = text(c, stand == null ? "" : "Stand: " + Hilfe.DATUM.format(new java.sql.Date(stand.getTime()).toLocalDate()), SWT.NONE);
    datum.setForeground(Color.COMMENT.getSWTColor());
    Label saldo = text(c, Hilfe.euro(k.getSaldo()), SWT.RIGHT);
    saldo.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END));
    if (k.getSaldo() < 0)
      saldo.setForeground(Color.ERROR.getSWTColor());

    Listener klick = e -> {
      if (e.button == 1)
        WisoAnsicht.starten(x -> Buchungen.oeffnen(k));
    };
    for (Label l : Arrays.asList(name, datum, saldo))
    {
      l.addListener(SWT.MouseUp, klick);
      l.setCursor(GUI.getDisplay().getSystemCursor(SWT.CURSOR_HAND));
      Menu m = new Menu(l);
      eintrag(m, "Buchungen zeigen", x -> Buchungen.oeffnen(k));
      if (online)
        eintrag(m, "Konto abrufen", x -> new KontoFetchUmsaetze().handleAction(k));
      eintrag(m, "Konto bearbeiten...", x -> new KontoNew().handleAction(k));
      eintrag(m, "Konto ausblenden...", x -> Hilfe.ausfuehren(() -> ausblenden(k)));
      new MenuItem(m, SWT.SEPARATOR);
      MenuItem in = new MenuItem(m, SWT.CASCADE);
      in.setText("In Block verschieben");
      Menu u = new Menu(in);
      in.setMenu(u);
      for (String s : bloecke)
        if (!s.equals(OHNE) && !s.equals(block(k)))
          eintrag(u, s, x -> Hilfe.ausfuehren(() -> verschieben(List.of(k), s)));
      if (!block(k).equals(OHNE))
        eintrag(u, "Aus dem Block entfernen", x -> Hilfe.ausfuehren(() -> verschieben(List.of(k), null)));
      eintrag(u, "Neuer Block...", x -> Hilfe.ausfuehren(() -> verschieben(List.of(k), fragen("Neuer Block", ""))));
      l.setMenu(m);
    }
  }

  private static Label text(Composite c, String s, int stil)
  {
    Label l = new Label(c, stil);
    l.setText(s.replace("&", "&&"));
    return l;
  }

  private static void strich(Composite c)
  {
    GridData d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 4;
    new Label(c, SWT.SEPARATOR | SWT.HORIZONTAL).setLayoutData(d);
  }

  private static void eintrag(Menu m, String text, Action a)
  {
    MenuItem i = new MenuItem(m, SWT.PUSH);
    i.setText(text.replace("&", "&&"));
    i.addListener(SWT.Selection, e -> WisoAnsicht.starten(a));
  }

  private static String fragen(String titel, String alt) throws Exception
  {
    TextDialog d = new TextDialog(TextDialog.POSITION_CENTER);
    d.setTitle(titel);
    d.setText(alt.isEmpty() ? "Wie soll der Block heißen?" : "Wie soll der Block „" + alt + "“ künftig heißen?");
    d.setLabelText("Name");
    Object o = d.open();
    String s = o == null ? "" : o.toString().trim();
    if (s.isEmpty() || s.equalsIgnoreCase(OHNE) || s.startsWith(Saldoblock.VORSATZ))
      throw new ApplicationException("Bitte einen anderen Namen eingeben.");
    return s;
  }

  private void verschieben(List<Konto> konten, String block) throws Exception
  {
    for (Konto k : konten)
    {
      k.setKategorie(block);
      k.store();
    }
    malen();
  }

  private void umbenennen(String name, List<Konto> konten, List<String> alle) throws Exception
  {
    String neu = fragen("Block umbenennen", name);
    Collections.replaceAll(alle, name, neu);
    WisoAnsicht.EINSTELLUNGEN.setAttribute(FOLGE, alle.toArray(new String[0]));
    verschieben(konten, neu);
  }

  private void schieben(String name, List<String> alle, int richtung) throws Exception
  {
    int i = alle.indexOf(name);
    if (i + richtung < 0 || i + richtung >= alle.size())
      return;
    Collections.swap(alle, i, i + richtung);
    WisoAnsicht.EINSTELLUNGEN.setAttribute(FOLGE, alle.toArray(new String[0]));
    malen();
  }

  /** Zeigt neue Kontostaende nach einem Abruf. */
  private class Salden implements MessageConsumer
  {
    @Override
    public Class<?>[] getExpectedMessageTypes()
    {
      return new Class[] { SaldoMessage.class };
    }

    @Override
    public boolean autoRegister()
    {
      return false;
    }

    @Override
    public void handleMessage(Message m)
    {
      GUI.getDisplay().asyncExec(() -> {
        if (!inhalt.isDisposed())
          WisoAnsicht.starten(x -> Hilfe.ausfuehren(Startseite.this::malen));
      });
    }
  }
}
