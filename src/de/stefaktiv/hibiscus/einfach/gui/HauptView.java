/**********************************************************************
 *
 * Hibiscus Einfach - seniorengerechte Oberflaeche fuer Hibiscus
 * Copyright (c) 2026 stefaktiv
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version. See the file LICENSE for details.
 *
 * Inoffizielles Zusatz-Plugin, kein Bestandteil von Hibiscus/Jameica.
 *
 **********************************************************************/
package de.stefaktiv.hibiscus.einfach.gui;

import java.rmi.RemoteException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.hbci.HBCI;
import de.willuhn.jameica.hbci.gui.action.KontoFetchUmsaetze;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil;
import de.willuhn.jameica.hbci.server.VerwendungszweckUtil.Tag;
import de.willuhn.jameica.hbci.synchronize.SynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.SynchronizeEngine;
import de.willuhn.jameica.services.BeanService;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.messaging.QueryMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;
import de.willuhn.util.ProgressMonitor;

/**
 * Die einfache Hauptansicht: Konto oben auswaehlen, darunter zwei grosse
 * Knoepfe und die Liste der Umsaetze.
 */
public class HauptView extends AbstractView
{
  /** Formatierung fuer Geldbetraege: 1.234,56 */
  public final static DecimalFormat GELD = new DecimalFormat("#,##0.00",DecimalFormatSymbols.getInstance(Locale.GERMANY));

  /** Was zuletzt bei der Bank angestossen wurde (fuer die Rueckmeldung). */
  static String letzteAktion = null;

  private List<Konto> konten   = new ArrayList<Konto>();
  private Combo kontoAuswahl   = null;
  private Label kontostand     = null;
  private Label kontostandDatum = null;
  private Label status         = null;
  private Button details       = null;
  private Table tabelle        = null;
  private Button holen         = null;
  private Button ueberweisen   = null;
  private Button alle          = null;

  /** Anzahl der Kontoauszuege vor dem Sammelabruf (um neue zu zaehlen). */
  private static int auszuegeVorher = -1;
  private List<Umsatz> umsaetze = new ArrayList<Umsatz>();

  /** Spalte "Geprueft" sichtbar? (Einstellung des Helfers, Standard: nein) */
  private boolean spalteGeprueft = false;
  /** Spaltenindizes (verschieben sich, wenn die Spalte "Geprueft" vorne eingeblendet ist). */
  private int spDatum, spName, spZweck, spBetrag;
  /** Zuletzt beruecksichtigte Tabellenbreite (fuer die Spaltenanpassung). */
  private int letzteBreite = -1;
  /** Nur ein Konto, das bei der Bank abgerufen werden kann? */
  private boolean einKonto = false;
  /** Knopf "Nachrichten der Bank" (Briefumschlag). */
  private Button brief = null;
  /** Das gerade offene Kontextmenue. */
  private GrossesMenue menue = null;

  /** Suchfeld ueber der Umsatzliste. */
  private Text suche = null;
  private Button sucheLoeschen = null;
  /** Anzahl Treffer und Summe der Suche. */
  private Label treffer = null;
  /** Zaehler, damit nur die letzte Eingabe eine Suche ausloest. */
  private int suchNr = 0;
  /** Suchtexte aller Umsaetze des Kontos (wird beim ersten Suchen aufgebaut). */
  private List<Object[]> suchIndex = null;
  private String suchIndexKonto = null;

  /** Strg+F: ins Suchfeld springen. */
  private final org.eclipse.swt.widgets.Listener strgF = e -> {
    if ((e.stateMask & SWT.CTRL) == 0 || (e.stateMask & SWT.ALT) != 0 || Character.toLowerCase((char) e.keyCode) != 'f')
      return;
    if (this.suche == null || this.suche.isDisposed() || !this.suche.isVisible())
      return;
    if (!(e.widget instanceof org.eclipse.swt.widgets.Control) || ((org.eclipse.swt.widgets.Control) e.widget).getShell() != this.suche.getShell())
      return;
    e.doit = false;
    this.suche.setFocus();
    this.suche.selectAll();
  };

  private MessageConsumer syncListener   = new SyncListener(false);
  private MessageConsumer engineListener = new SyncListener(true);

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Mein Konto");
    Modus.titelKnoepfeAusblenden();

    Composite root = new Composite(getParent(),SWT.NONE);
    GridLayout gl = new GridLayout(1,false);
    gl.marginWidth = 10;
    gl.marginHeight = 10;
    gl.verticalSpacing = 10;
    root.setLayout(gl);
    root.setLayoutData(new GridData(GridData.FILL_BOTH));

    ////////////////////////////////////////////////////////////////
    // Obere Zeile: Kontoauswahl, Kontostand und ganz rechts (wo man das Schliessen
    // gewohnt ist) die Nachrichten der Bank (Briefumschlag) und "Programm schliessen".
    // Alles in EINER Zeile, damit fuer die Umsatzliste moeglichst viel Platz bleibt.
    Composite oben = new Composite(root,SWT.NONE);
    GridLayout gl2 = new GridLayout(5,false);
    gl2.marginWidth = 0;
    gl2.marginHeight = 0;
    gl2.horizontalSpacing = 15;
    oben.setLayout(gl2);
    oben.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    Stil.label(oben,"Konto:",Stil.gross()).setLayoutData(new GridData(GridData.VERTICAL_ALIGN_CENTER));

    this.kontoAuswahl = new Combo(oben,SWT.READ_ONLY | SWT.DROP_DOWN);
    this.kontoAuswahl.setFont(Stil.fett());
    this.kontoAuswahl.setVisibleItemCount(10);
    GridData gdKonto = new GridData(GridData.FILL_HORIZONTAL | GridData.VERTICAL_ALIGN_CENTER);
    gdKonto.widthHint = Stil.getGroesse() * 12; // darf schrumpfen, damit rechts alles Platz hat
    this.kontoAuswahl.setLayoutData(gdKonto);

    Composite stand = new Composite(oben,SWT.NONE);
    GridLayout gl3 = new GridLayout(1,false);
    gl3.marginHeight = 0;
    gl3.verticalSpacing = 0;
    stand.setLayout(gl3);
    stand.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END | GridData.VERTICAL_ALIGN_CENTER));
    this.kontostand = Stil.label(stand,"",Stil.gross());
    this.kontostand.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END));
    this.kontostandDatum = Stil.label(stand,"",Stil.normal());
    this.kontostandDatum.setForeground(Stil.grau());
    this.kontostandDatum.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END));

    int knopfHoehe = Stil.getGroesse() * 3 + 6;
    this.brief = new Button(oben,SWT.PUSH);
    GridData gdBrief = new GridData(GridData.HORIZONTAL_ALIGN_END | GridData.VERTICAL_ALIGN_CENTER);
    gdBrief.heightHint = knopfHoehe;
    gdBrief.widthHint = Stil.getGroesse() * 5;
    this.brief.setLayoutData(gdBrief);
    this.brief.addListener(SWT.Selection,e -> {
      NachrichtenDialog.zeigen();
      briefAktualisieren();
    });
    briefAktualisieren();

    Button beenden = new Button(oben,SWT.PUSH);
    beenden.setText(" Programm schließen ");
    beenden.setImage(Stil.bildSchliessen());
    beenden.setFont(Stil.knopf());
    GridData gdB = new GridData(GridData.HORIZONTAL_ALIGN_END | GridData.VERTICAL_ALIGN_CENTER);
    gdB.heightHint = knopfHoehe;
    beenden.setLayoutData(gdB);
    beenden.addListener(SWT.Selection,e -> beenden());

    ////////////////////////////////////////////////////////////////
    // Die grossen Knoepfe (einzeilig). Gibt es nur ein Konto, das bei der Bank abgerufen werden kann,
    // entfaellt "Alle Konten abrufen" - der Abruf-Knopf holt dann auch gleich die Kontoauszuege.
    this.einKonto = anzahlOnlineKonten() <= 1;
    Composite knoepfe = new Composite(root,SWT.NONE);
    GridLayout gl4 = new GridLayout(this.einKonto ? 2 : 3,true);
    gl4.marginWidth = 0;
    gl4.marginHeight = 0;
    gl4.horizontalSpacing = 20;
    knoepfe.setLayout(gl4);
    knoepfe.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    this.holen = Stil.knopfEinzeilig(knoepfe,this.einKonto ? "Aktuelle Kontoumsätze holen" : "Dieses Konto abrufen");
    this.holen.setToolTipText(this.einKonto ? "Holt die Umsätze und – wo die Bank es anbietet – die elektronischen Kontoauszüge"
                                            : "Holt Kontostand und Umsätze des oben gewählten Kontos");
    this.holen.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        if (einKonto)
          alleHolen(); // ein Konto: Umsaetze UND Kontoauszuege
        else
          umsaetzeHolen();
      }
    });

    if (!this.einKonto)
    {
      this.alle = Stil.knopfEinzeilig(knoepfe,"Alle Konten abrufen");
      this.alle.setToolTipText("Holt Umsätze aller Konten und – wo die Bank es anbietet – die elektronischen Kontoauszüge");
      this.alle.addSelectionListener(new SelectionAdapter() {
        @Override
        public void widgetSelected(SelectionEvent e)
        {
          alleHolen();
        }
      });
    }

    this.ueberweisen = Stil.knopfEinzeilig(knoepfe,"Überweisung veranlassen");
    this.ueberweisen.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        if (bitteWarten())
          return;
        Konto k = getKonto();
        if (k != null)
          GUI.startView(UeberweisungView.class,k);
      }
    });

    ////////////////////////////////////////////////////////////////
    // Eine einzige Statuszeile + Knopf fuer das komplette Protokoll
    Composite statusZeile = new Composite(root,SWT.NONE);
    GridLayout glS = new GridLayout(2,false);
    glS.marginWidth = 0;
    glS.marginHeight = 0;
    statusZeile.setLayout(glS);
    statusZeile.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    this.status = new Label(statusZeile,SWT.NONE); // bewusst ohne Umbruch: immer genau eine Zeile
    this.status.setFont(Stil.fett());
    GridData gdStatus = new GridData(GridData.FILL_HORIZONTAL | GridData.VERTICAL_ALIGN_CENTER);
    gdStatus.widthHint = 100; // verhindert, dass lange Texte das Fenster verbreitern
    this.status.setLayoutData(gdStatus);

    this.details = Stil.kleinerKnopf(statusZeile,"Details ...");
    this.details.setFont(Stil.normal());
    this.details.setToolTipText("Zeigt alle Einzelheiten zum letzten Bankvorgang");
    this.details.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END | GridData.VERTICAL_ALIGN_CENTER));
    this.details.addListener(SWT.Selection,e -> ProtokollDialog.zeigen());
    zeigeDetailsKnopf();

    ////////////////////////////////////////////////////////////////
    // Suche: z.B. "Wann/welchen Betrag habe ich an Firma Mueller ueberwiesen?"
    Composite suchZeile = new Composite(root,SWT.NONE);
    GridLayout glSu = new GridLayout(4,false);
    glSu.marginWidth = 0;
    glSu.marginHeight = 0;
    glSu.horizontalSpacing = 10;
    suchZeile.setLayout(glSu);
    suchZeile.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    Stil.label(suchZeile,"Suchen:",Stil.fett()).setLayoutData(new GridData(GridData.VERTICAL_ALIGN_CENTER));

    this.suche = new Text(suchZeile,SWT.BORDER | SWT.SINGLE);
    this.suche.setFont(Stil.normal());
    this.suche.setMessage("Name, Verwendungszweck oder Betrag");
    this.suche.setToolTipText("Durchsucht alle Umsätze dieses Kontos – auch ältere (Strg+F)");
    GridData gdSu = new GridData(GridData.VERTICAL_ALIGN_CENTER);
    gdSu.widthHint = Stil.getGroesse() * 25;
    this.suche.setLayoutData(gdSu);
    this.suche.addListener(SWT.Modify,e -> {
      // kurz warten, bis die Eingabe zur Ruhe kommt (nicht bei jedem Buchstaben neu laden)
      final int nr = ++this.suchNr;
      GUI.getDisplay().timerExec(350,() -> {
        if (nr == this.suchNr)
          aktualisieren();
      });
      zeigeSucheLoeschen();
    });
    this.suche.addListener(SWT.KeyDown,e -> {
      if (e.keyCode == SWT.ESC)
      {
        e.doit = false;
        sucheBeenden();
      }
      else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR || e.keyCode == SWT.ARROW_DOWN)
      {
        // Enter oder Pfeil nach unten: in die Trefferliste wechseln
        e.doit = false;
        ++this.suchNr;
        aktualisieren();
        if (!this.umsaetze.isEmpty())
        {
          this.tabelle.setFocus();
          this.tabelle.setSelection(0);
          Umsatz u = getAusgewaehlt();
          if (u != null && istNeu(u))
            setGelesen(u,true);
        }
      }
    });

    this.sucheLoeschen = Stil.kleinerKnopf(suchZeile,"Suche beenden");
    this.sucheLoeschen.setFont(Stil.normal());
    this.sucheLoeschen.setLayoutData(new GridData(GridData.VERTICAL_ALIGN_CENTER));
    this.sucheLoeschen.addListener(SWT.Selection,e -> sucheBeenden());

    this.treffer = new Label(suchZeile,SWT.NONE);
    this.treffer.setFont(Stil.normal());
    GridData gdTr = new GridData(GridData.FILL_HORIZONTAL | GridData.VERTICAL_ALIGN_CENTER);
    gdTr.widthHint = 100; // lange Texte sollen das Fenster nicht verbreitern
    this.treffer.setLayoutData(gdTr);
    zeigeSucheLoeschen();

    // Strg+F springt ins Suchfeld (nur, solange diese Seite angezeigt wird)
    GUI.getDisplay().addFilter(SWT.KeyDown,this.strgF);

    ////////////////////////////////////////////////////////////////
    // Umsatzliste
    this.tabelle = new Table(root,SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE | SWT.V_SCROLL);
    this.tabelle.setFont(Stil.normal());
    this.tabelle.setHeaderVisible(true);
    this.tabelle.setLinesVisible(true);
    this.tabelle.setLayoutData(new GridData(GridData.FILL_BOTH));

    int g = Stil.getGroesse();
    this.spalteGeprueft = Stil.isSpalteGeprueft();
    int o = 0;
    if (this.spalteGeprueft)
    {
      TableColumn c = spalte("Geprüft",g * 6,SWT.CENTER);
      c.setToolTipText("Als geprüft markieren: Alt+G · als ungeprüft markieren: Strg+Alt+G");
      o = 1;
    }
    spDatum  = o;     spalte("Datum",              g * 8,  SWT.LEFT);
    spName   = o + 1; spalte("Von / An",           g * 18, SWT.LEFT);
    spZweck  = o + 2; spalte("Verwendungszweck",   g * 30, SWT.LEFT);
    spBetrag = o + 3; spalte("Betrag",             g * 9,  SWT.RIGHT);

    this.tabelle.addListener(SWT.DefaultSelection,e -> details());

    // Einmal angeklickt = gelesen
    this.tabelle.addListener(SWT.Selection,e -> {
      Umsatz u = getAusgewaehlt();
      if (u != null && istNeu(u))
        setGelesen(u,true);
    });

    // Original-Tastenkuerzel aus Hibiscus
    this.tabelle.addListener(SWT.KeyDown,e -> tastenkuerzel(e));

    // Rechte Maustaste
    kontextmenue();

    // Spalte "Verwendungszweck" nimmt immer den restlichen Platz ein,
    // damit der Betrag ganz rechts nie abgeschnitten wird.
    // (zusaetzlich verzoegert: manche Systeme melden die neue Breite erst nach dem Resize-Ereignis,
    // z.B. direkt nach dem Maximieren des Fensters)
    this.tabelle.addListener(SWT.Resize,e -> spaltenAnpassen());

    // Zusaetzlich beim Zeichnen pruefen: Erst dann steht die endgueltige Breite sicher fest
    // (nach Maximieren/Vollbild melden manche Systeme die neue Groesse erst spaet).
    this.tabelle.addListener(SWT.Paint,e -> {
      int w = tabelle.getClientArea().width;
      if (w != letzteBreite)
      {
        letzteBreite = w;
        spaltenAnpassen();
      }
    });
    GUI.getDisplay().asyncExec(() -> spaltenAnpassen()); // nochmal, wenn das Fenster fertig aufgebaut ist

    ////////////////////////////////////////////////////////////////
    // Fusszeile
    Composite unten = new Composite(root,SWT.NONE);
    GridLayout glU = new GridLayout(2,false);
    glU.horizontalSpacing = 15;
    unten.setLayout(glU);
    unten.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    Label hinweis = Stil.label(unten,"Tipp: Neue Umsätze sind fett. Doppelklick zeigt Einzelheiten.",Stil.normal());
    hinweis.setForeground(Stil.grau());
    hinweis.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    Button experte = Stil.kleinerKnopf(unten,"Einstellungen (für Helfer)");
    experte.setFont(Stil.normal()); // gleiche Schrift wie "Details ..."
    experte.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END | GridData.VERTICAL_ALIGN_CENTER));
    experte.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        if (GrosserDialog.frage("Einstellungen",
            "Die Einstellungen sind für Ihren Helfer gedacht.\n\nMöchten Sie wirklich zur ausführlichen Ansicht wechseln?",
            "Ja, wechseln","Nein, zurück"))
        {
          Modus.experte();
        }
      }
    });

    ////////////////////////////////////////////////////////////////
    // Daten laden
    ladeKonten();
    this.kontoAuswahl.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        Konto k = getKonto();
        try
        {
          if (k != null)
            Stil.SETTINGS.setAttribute("konto.id",k.getID());
        }
        catch (RemoteException re)
        {
          Logger.error("unable to store account id",re);
        }
        aktualisieren();
      }
    });
    aktualisieren();
    zeigeLetzteRueckmeldung();

    Application.getMessagingFactory().getMessagingQueue(SynchronizeBackend.QUEUE_STATUS).registerMessageConsumer(this.syncListener);
    Application.getMessagingFactory().getMessagingQueue(SynchronizeEngine.STATUS).registerMessageConsumer(this.engineListener);

    // Statusfenster von Jameica unterdruecken, stattdessen nur die letzte Meldung anzeigen
    BankProtokoll.installieren();
    BankProtokoll.setBeobachter(zeile -> {
      // Nur waehrend eines laufenden Vorgangs. Nach dem Ende bleibt unsere
      // Abschlussmeldung stehen, auch wenn Hibiscus noch Zeilen nachschiebt.
      if (letzteAktion != null)
        setStatus(zeile,null);
      zeigeDetailsKnopf();
    });
  }

  @Override
  public void unbind() throws ApplicationException
  {
    if (this.menue != null)
      this.menue.schliessen();
    BankProtokoll.setBeobachter(null);
    GUI.getDisplay().removeFilter(SWT.KeyDown,this.strgF);
    Application.getMessagingFactory().getMessagingQueue(SynchronizeBackend.QUEUE_STATUS).unRegisterMessageConsumer(this.syncListener);
    Application.getMessagingFactory().getMessagingQueue(SynchronizeEngine.STATUS).unRegisterMessageConsumer(this.engineListener);
  }

  /**
   * Gibt der Spalte "Verwendungszweck" den restlichen Platz.
   */
  private void spaltenAnpassen()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    TableColumn[] cols = this.tabelle.getColumns();
    int g = Stil.getGroesse();
    int rest = this.tabelle.getClientArea().width;
    for (int i=0;i<cols.length;++i)
    {
      if (i == spZweck)
        continue;
      // Immer mit der Sollbreite rechnen und diese auch setzen: Unter Linux (GTK) wird die
      // letzte Spalte automatisch bis zum Rand gezogen und meldet dann diese groessere
      // Breite zurueck - wuerde man damit rechnen, bliebe fuer den Verwendungszweck zu wenig.
      Object soll = cols[i].getData("soll");
      int w = (soll instanceof Integer) ? ((Integer) soll).intValue() : cols[i].getWidth();
      if (cols[i].getWidth() != w)
        cols[i].setWidth(w);
      rest -= w;
    }
    int zweck = Math.max(rest,g * 10);
    if (cols[spZweck].getWidth() != zweck)
      cols[spZweck].setWidth(zweck);
  }

  private TableColumn spalte(String name, int breite, int ausrichtung)
  {
    TableColumn c = new TableColumn(this.tabelle,ausrichtung);
    c.setText(name);
    c.setWidth(breite);
    c.setData("soll",Integer.valueOf(breite));
    return c;
  }

  /**
   * Fuellt die Kontoauswahl.
   */
  private void ladeKonten()
  {
    try
    {
      this.konten = new ArrayList<Konto>(KontoUtil.getKonten(KontoFilter.ACTIVE));

      // Alphabetisch nach dem angezeigten Namen sortieren (deutsche Sortierung, z.B. Umlaute richtig)
      final java.text.Collator collator = java.text.Collator.getInstance(Locale.GERMANY);
      final java.util.Map<Konto,String> namen = new java.util.HashMap<Konto,String>();
      for (Konto k : this.konten)
        namen.put(k,kontoName(k));
      this.konten.sort((a,b) -> collator.compare(namen.get(a),namen.get(b)));

      String last = Stil.SETTINGS.getString("konto.id",null);
      int select = 0;
      for (int i=0;i<this.konten.size();++i)
      {
        Konto k = this.konten.get(i);
        this.kontoAuswahl.add(kontoName(k));
        if (last != null && last.equals(k.getID()))
          select = i;
      }

      if (this.konten.isEmpty())
      {
        this.kontoAuswahl.add("(Kein Konto eingerichtet)");
        this.holen.setEnabled(false);
        this.ueberweisen.setEnabled(false);
        if (this.alle != null)
          this.alle.setEnabled(false);
      }
      this.kontoAuswahl.select(select);
      kontenBeschriften();
    }
    catch (Exception e)
    {
      Logger.error("unable to load accounts",e);
    }
  }

  /**
   * Schreibt hinter jedes Konto im Dropdown, wie viele neue (ungelesene) Umsaetze es hat,
   * z.B. "Girokonto  (endet auf 3000)  –  2 neu".
   */
  private void kontenBeschriften()
  {
    if (this.kontoAuswahl == null || this.kontoAuswahl.isDisposed() || this.konten.isEmpty())
      return;
    java.util.Map<String,Integer> neu = new java.util.HashMap<String,Integer>();
    try
    {
      de.willuhn.datasource.GenericIterator it = de.willuhn.jameica.hbci.messaging.NeueUmsaetze.getNeueUmsaetze();
      while (it.hasNext())
      {
        Umsatz u = (Umsatz) it.next();
        Konto k = u.getKonto();
        if (k == null)
          continue;
        neu.merge(k.getID(),1,Integer::sum);
      }
    }
    catch (Throwable t)
    {
      Logger.warn("unable to count new transactions: " + t);
    }

    int sel = this.kontoAuswahl.getSelectionIndex();
    for (int i=0;i<this.konten.size();++i)
    {
      try
      {
        Konto k = this.konten.get(i);
        Integer n = neu.get(k.getID());
        String text = kontoName(k) + (n != null && n > 0 ? "  –  " + n + " neu" : "");
        if (!text.equals(this.kontoAuswahl.getItem(i)))
          this.kontoAuswahl.setItem(i,text);
      }
      catch (Exception e)
      {
        Logger.warn("unable to label account: " + e);
      }
    }
    if (sel >= 0 && this.kontoAuswahl.getSelectionIndex() != sel)
      this.kontoAuswahl.select(sel);
  }

  /**
   * Liefert einen gut lesbaren Namen fuer das Konto.
   * @param k das Konto.
   * @return Name.
   * @throws RemoteException
   */
  static String kontoName(Konto k) throws RemoteException
  {
    String bez  = k.getBezeichnung();
    String iban = k.getIban();
    StringBuilder sb = new StringBuilder();
    if (bez != null && bez.trim().length() > 0)
      sb.append(bez.trim());
    else
      sb.append(k.getName());
    if (iban != null && iban.length() > 4)
      sb.append("  (endet auf ").append(iban.substring(iban.length() - 4)).append(")");
    return sb.toString();
  }

  /**
   * Liefert das ausgewaehlte Konto.
   * @return das Konto oder NULL.
   */
  private Konto getKonto()
  {
    int i = this.kontoAuswahl.getSelectionIndex();
    if (i < 0 || i >= this.konten.size())
      return null;
    return this.konten.get(i);
  }

  /**
   * Startet den Abruf der Umsaetze des gewaehlten Kontos bei der Bank.
   */
  private void umsaetzeHolen()
  {
    if (bitteWarten())
      return;
    Konto k = getKonto();
    if (k == null)
      return;
    try
    {
      BankProtokoll.setSammeln(false);
      letzteAktion = "umsaetze";
      setStatus("Bitte warten – die Bank wird abgefragt ...",null);
      new KontoFetchUmsaetze().handleAction(k);
    }
    catch (ApplicationException ae)
    {
      letzteAktion = null;
      setStatus("",null);
      GrosserDialog.mitteilung("Hinweis",ae.getMessage());
    }
  }

  /**
   * Startet den Abruf aller Konten inkl. elektronischer Kontoauszuege.
   */
  private void alleHolen()
  {
    if (bitteWarten())
      return;
    try
    {
      auszuegeVorher = AlleKontenAbrufen.anzahlKontoauszuege();
      BankProtokoll.setSammeln(true);
      FehlerWeiter.aktivieren();
      letzteAktion = "alle";
      setStatus(this.einKonto ? "Bitte warten – die Bank wird abgefragt ..." : "Bitte warten – alle Konten werden abgefragt ...",null);
      AlleKontenAbrufen.starten();
    }
    catch (ApplicationException ae)
    {
      FehlerWeiter.deaktivieren();
      BankProtokoll.setSammeln(false);
      letzteAktion = null;
      setStatus("",null);
      GrosserDialog.mitteilung("Hinweis",ae.getMessage());
    }
    catch (Exception e)
    {
      // z.B. OperationCanceledException
      FehlerWeiter.deaktivieren();
      BankProtokoll.setSammeln(false);
      letzteAktion = null;
      setStatus("Der Vorgang wurde abgebrochen.",Stil.grau());
    }
  }

  /**
   * Prueft, ob gerade noch ein Bankvorgang laeuft. Wenn ja, wird ein Hinweis angezeigt.
   * Ohne diese Pruefung wuerde Hibiscus einen zweiten Vorgang nur mit einer Meldung in der
   * (ausgeblendeten) Statusleiste ablehnen - die Bedienerin saehe also gar nichts.
   * @return true, wenn gewartet werden muss.
   */
  private boolean bitteWarten()
  {
    if (!bankVorgangLaeuft())
      return false;
    GrosserDialog.mitteilung("Bitte warten","Es läuft gerade noch ein Abruf bei der Bank.\n\nBitte warten Sie, bis er beendet ist. Den Fortschritt sehen Sie in der Zeile unter den Knöpfen.");
    return true;
  }

  /**
   * @return true, wenn gerade irgendein Bankvorgang laeuft.
   */
  static boolean bankVorgangLaeuft()
  {
    try
    {
      BeanService bs = Application.getBootLoader().getBootable(BeanService.class);
      SynchronizeEngine engine = bs.get(SynchronizeEngine.class);
      for (SynchronizeBackend b : engine.getBackends())
      {
        if (b.getCurrentSession() != null)
          return true;
      }
    }
    catch (Throwable t)
    {
      Logger.warn("unable to check running synchronization: " + t);
    }
    return false;
  }

  /**
   * Zeigt einen Status-Text unter den Knoepfen an.
   */
  private void setStatus(String text, org.eclipse.swt.graphics.Color farbe)
  {
    if (this.status == null || this.status.isDisposed())
      return;
    String t = text != null ? text : "";
    this.status.setText(Stil.ohneKuerzel(t));
    this.status.setToolTipText(t.length() > 0 ? t : null);
    this.status.setForeground(farbe);
    zeigeDetailsKnopf();
    this.status.getParent().getParent().layout(true,true);
  }

  /**
   * Blendet den "Details"-Knopf nur ein, wenn es auch ein Protokoll gibt.
   */
  private void zeigeDetailsKnopf()
  {
    if (this.details == null || this.details.isDisposed())
      return;
    String p = BankProtokoll.getProtokoll();
    boolean sichtbar = p != null && p.trim().length() > 0;
    if (this.details.getVisible() == sichtbar)
      return;
    this.details.setVisible(sichtbar);
    ((GridData) this.details.getLayoutData()).exclude = !sichtbar;
    this.details.getParent().getParent().layout(true,true);
  }

  /**
   * Zeigt nach einem Seitenwechsel (z.B. nach einer Ueberweisung) den aktuellen Stand an.
   */
  private void zeigeLetzteRueckmeldung()
  {
    if ("ueberweisung".equals(letzteAktion))
      setStatus("Die Überweisung wird an die Bank übermittelt ...",null);
    else if ("alle".equals(letzteAktion))
      setStatus("Bitte warten – alle Konten werden abgefragt ...",null);
    else if ("umsaetze".equals(letzteAktion))
      setStatus("Bitte warten – die Bank wird abgefragt ...",null);
  }

  /**
   * Laedt Kontostand und Umsatzliste neu.
   */
  private void aktualisieren()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;

    this.tabelle.removeAll();
    this.umsaetze.clear();
    this.kontostand.setText("");
    this.kontostandDatum.setText("");

    Konto k = getKonto();
    if (k == null)
      return;

    try
    {
      boolean offline = k.hasFlag(Konto.FLAG_OFFLINE);
      this.holen.setEnabled(!offline);
      this.ueberweisen.setEnabled(!offline);

      Date datum = k.getSaldoDatum();
      double saldo = k.getSaldo();
      this.kontostand.setText("Kontostand: " + GELD.format(saldo) + " €");
      this.kontostand.setForeground(saldo < 0 ? Stil.rot() : null);
      this.kontostandDatum.setText(datum != null ? "Stand: " + HBCI.LONGDATEFORMAT.format(datum) + " Uhr" : "Noch nicht abgerufen");

      String q = getSuchtext();
      if (q.length() > 0)
      {
        // Suche: alle Umsaetze des Kontos (auch aeltere als der normale Zeitraum)
        List<Umsatz> gefunden = suchen(k,q);
        double summe = 0d;
        int zeile = 0;
        for (Umsatz u : gefunden)
        {
          this.umsaetze.add(u);
          summe += u.getBetrag();
          TableItem item = new TableItem(this.tabelle,SWT.NONE);
          if (zeile++ % 2 == 1)
            item.setBackground(Stil.hell());
          zeichnen(item,u);
        }
        if (this.umsaetze.isEmpty())
        {
          TableItem item = new TableItem(this.tabelle,SWT.NONE);
          item.setText(spZweck,"Keine passenden Umsätze gefunden.");
          item.setForeground(Stil.grau());
          setTreffer("In diesem Konto nichts gefunden.",Stil.grau());
        }
        else
        {
          int n = this.umsaetze.size();
          setTreffer((n == 1 ? "1 Treffer" : n + " Treffer") + ", zusammen " + (summe > 0 ? "+" : "") + GELD.format(summe) + " €",
                     summe < 0 ? Stil.rot() : Stil.gruen());
        }
      }
      else
      {
        setTreffer("",null);
        int tage = Stil.SETTINGS.getInt("umsaetze.tage",180);
        DBIterator list = k.getUmsaetze(tage);
        int zeile = 0;
        while (list.hasNext())
        {
          Umsatz u = (Umsatz) list.next();
          this.umsaetze.add(u);

          TableItem item = new TableItem(this.tabelle,SWT.NONE);
          if (zeile++ % 2 == 1)
            item.setBackground(Stil.hell());
          zeichnen(item,u);
        }

        if (this.umsaetze.isEmpty())
        {
          TableItem item = new TableItem(this.tabelle,SWT.NONE);
          item.setText(spZweck,"Noch keine Umsätze vorhanden.");
          item.setForeground(Stil.grau());
        }
      }
    }
    catch (Exception e)
    {
      Logger.error("unable to load transactions",e);
      setStatus("Die Umsätze konnten nicht angezeigt werden.",Stil.rot());
    }
    kontenBeschriften();
    briefAktualisieren(); // ggf. neue Nachrichten der Bank nach einem Abruf
  }

  /**
   * @return der eingegebene Suchtext (getrimmt) oder "".
   */
  private String getSuchtext()
  {
    if (this.suche == null || this.suche.isDisposed())
      return "";
    return this.suche.getText().trim();
  }

  /**
   * Beendet die Suche und zeigt wieder die normale Umsatzliste.
   */
  private void sucheBeenden()
  {
    if (this.suche == null || this.suche.isDisposed())
      return;
    if (this.suche.getText().length() > 0)
      this.suche.setText(""); // loest ueber den Modify-Listener das Neuladen aus
    ++this.suchNr;
    aktualisieren();
    this.suchIndex = null; // Speicher freigeben
    this.suchIndexKonto = null;
  }

  /**
   * Knopf "Suche beenden" nur zeigen, wenn etwas im Suchfeld steht.
   */
  private void zeigeSucheLoeschen()
  {
    if (this.sucheLoeschen == null || this.sucheLoeschen.isDisposed())
      return;
    boolean sichtbar = getSuchtext().length() > 0;
    if (this.sucheLoeschen.getVisible() == sichtbar)
      return;
    this.sucheLoeschen.setVisible(sichtbar);
    this.sucheLoeschen.getParent().layout(true,true);
  }

  private void setTreffer(String text, org.eclipse.swt.graphics.Color farbe)
  {
    if (this.treffer == null || this.treffer.isDisposed())
      return;
    this.treffer.setText(Stil.ohneKuerzel(text));
    this.treffer.setToolTipText(text != null && text.length() > 0 ? text : null);
    this.treffer.setForeground(farbe);
  }

  /**
   * Sucht in allen Umsaetzen des Kontos. Jedes Suchwort muss vorkommen (z.B. "Müller 2025").
   * Gesucht wird in Name, IBAN, vollstaendigem Verwendungszweck, Datum und Betrag.
   * Umlaute werden vereinheitlicht: "Müller" findet auch "Mueller" und umgekehrt.
   */
  private List<Umsatz> suchen(Konto k, String q) throws RemoteException
  {
    if (this.suchIndex == null || !k.getID().equals(this.suchIndexKonto))
    {
      List<Object[]> index = new ArrayList<Object[]>();
      DBIterator list = k.getUmsaetze();
      while (list.hasNext())
      {
        Umsatz u = (Umsatz) list.next();
        index.add(new Object[]{u,suchtextFuer(u)});
      }
      this.suchIndex = index;
      this.suchIndexKonto = k.getID();
    }

    String[] woerter = normalisieren(q).split("\\s+");
    for (int i=0;i<woerter.length;++i)
    {
      // "25.50" wie "25,50" behandeln
      if (woerter[i].matches("\\d+\\.\\d{1,2}"))
        woerter[i] = woerter[i].replace('.',',');
    }

    List<Umsatz> result = new ArrayList<Umsatz>();
    for (Object[] o : this.suchIndex)
    {
      String text = (String) o[1];
      boolean passt = true;
      for (String w : woerter)
      {
        if (w.length() > 0 && !text.contains(w))
        {
          passt = false;
          break;
        }
      }
      if (passt)
        result.add((Umsatz) o[0]);
    }
    return result;
  }

  /**
   * Baut den durchsuchbaren Text eines Umsatzes.
   */
  private static String suchtextFuer(Umsatz u) throws RemoteException
  {
    StringBuilder sb = new StringBuilder();
    sb.append(nichtNull(u.getGegenkontoName())).append(' ');
    sb.append(nichtNull(u.getGegenkontoNummer())).append(' ');
    sb.append(nichtNull(VerwendungszweckUtil.toString(u," "))).append(' ');
    if (u.getDatum() != null)
      sb.append(HBCI.DATEFORMAT.format(u.getDatum())).append(' ');
    double b = Math.abs(u.getBetrag());
    sb.append(GELD.format(b)).append(' ');                       // 1.234,56
    sb.append(GELD.format(b).replace(".","")).append(' ');       // 1234,56
    return normalisieren(sb.toString());
  }

  /**
   * Kleinschreibung und einheitliche Umlaute (ä -> ae usw.), damit die Schreibweise egal ist.
   */
  static String normalisieren(String s)
  {
    if (s == null)
      return "";
    return s.toLowerCase(Locale.GERMANY)
            .replace("ä","ae").replace("ö","oe").replace("ü","ue").replace("ß","ss")
            .replace('\n',' ').replace('\r',' ');
  }

  /**
   * Fuellt bzw. aktualisiert eine Tabellenzeile.
   * Neue (ungelesene) Umsaetze werden fett dargestellt.
   */
  private void zeichnen(TableItem item, Umsatz u) throws RemoteException
  {
    boolean vorgemerkt = u.hasFlag(Umsatz.FLAG_NOTBOOKED);
    double betrag = u.getBetrag();

    if (this.spalteGeprueft)
      item.setImage(0,u.hasFlag(Umsatz.FLAG_CHECKED) ? Stil.bildHaken() : null);

    item.setText(spDatum,u.getDatum() != null ? HBCI.DATEFORMAT.format(u.getDatum()) : "");
    item.setText(spName,nichtNull(u.getGegenkontoName()));
    item.setText(spZweck,(vorgemerkt ? "(vorgemerkt) " : "") + zweck(u));
    item.setText(spBetrag,(betrag > 0 ? "+" : "") + GELD.format(betrag) + " €");
    item.setFont(istNeu(u) ? Stil.fett() : Stil.normal());
    if (vorgemerkt)
      item.setForeground(Stil.grau());
    else
      item.setForeground(spBetrag,betrag < 0 ? Stil.rot() : Stil.gruen());
  }

  /**
   * @return true, wenn der Umsatz in Hibiscus als neu/ungelesen gilt.
   */
  private static boolean istNeu(Umsatz u)
  {
    try
    {
      return de.willuhn.jameica.hbci.messaging.NeueUmsaetze.isNew(u);
    }
    catch (Throwable t)
    {
      return false;
    }
  }

  /**
   * @return der in der Liste ausgewaehlte Umsatz oder NULL.
   */
  private Umsatz getAusgewaehlt()
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return null;
    int i = this.tabelle.getSelectionIndex();
    if (i < 0 || i >= this.umsaetze.size())
      return null;
    return this.umsaetze.get(i);
  }

  /**
   * Zeichnet die Zeile des Umsatzes neu (z.B. nach gelesen/ungelesen).
   */
  private void neuZeichnen(Umsatz u)
  {
    if (this.tabelle == null || this.tabelle.isDisposed())
      return;
    int i = this.umsaetze.indexOf(u);
    if (i < 0 || i >= this.tabelle.getItemCount())
      return;
    try
    {
      zeichnen(this.tabelle.getItem(i),u);
    }
    catch (Exception e)
    {
      Logger.warn("unable to redraw row: " + e);
    }
  }

  /**
   * Markiert einen Umsatz als gelesen/ungelesen - ueber dieselbe Funktion wie Hibiscus selbst,
   * damit beide Ansichten uebereinstimmen.
   */
  private void setGelesen(Umsatz u, boolean gelesen)
  {
    if (u == null)
      return;
    try
    {
      if (gelesen)
        de.willuhn.jameica.hbci.messaging.NeueUmsaetze.setRead(u);
      else
        de.willuhn.jameica.hbci.messaging.NeueUmsaetze.setUnread(u);
    }
    catch (Throwable t)
    {
      Logger.warn("unable to change read flag: " + t);
    }
    neuZeichnen(u);
    kontenBeschriften();
  }

  /**
   * Markiert alle neuen Umsaetze (aller Konten) als gelesen.
   */
  private void alleGelesen()
  {
    try
    {
      // Achtung: Hibiscus laedt danach die aktuelle Seite selbst komplett neu
      // (GUI.startView). Diese Instanz ist danach nicht mehr aktiv - also hier
      // anschliessend nichts mehr zeichnen.
      de.willuhn.jameica.hbci.messaging.NeueUmsaetze.setAllRead();
    }
    catch (Throwable t)
    {
      Logger.warn("unable to mark all read: " + t);
    }
  }

  /**
   * Setzt/entfernt das Hibiscus-Kennzeichen "geprueft" - ueber die Original-Aktionen von Hibiscus.
   * Nur aktiv, wenn die Spalte "Geprueft" eingeblendet ist.
   */
  private void setGeprueft(Umsatz u, boolean geprueft)
  {
    if (u == null || !this.spalteGeprueft)
      return;
    try
    {
      if (geprueft)
        new de.willuhn.jameica.hbci.gui.action.UmsatzMarkChecked().handleAction(u);
      else
        new de.willuhn.jameica.hbci.gui.action.UmsatzMarkUnChecked().handleAction(u);
    }
    catch (ApplicationException ae)
    {
      GrosserDialog.mitteilung("Hinweis",ae.getMessage());
    }
    catch (Throwable t)
    {
      Logger.warn("unable to change checked flag: " + t);
    }
    neuZeichnen(u);
    kontenBeschriften();
  }

  /**
   * Tastenkuerzel wie im Original-Hibiscus:
   * Alt+L gelesen, Strg+Alt+L ungelesen, Umschalt+Alt+L alle gelesen,
   * Alt+G geprueft, Strg+Alt+G ungeprueft (nur bei eingeblendeter Spalte).
   */
  private void tastenkuerzel(org.eclipse.swt.widgets.Event e)
  {
    if ((e.stateMask & SWT.ALT) == 0)
      return;
    boolean strg = (e.stateMask & SWT.CTRL) != 0;
    boolean umschalt = (e.stateMask & SWT.SHIFT) != 0;
    char c = Character.toLowerCase((char) e.keyCode);
    Umsatz u = getAusgewaehlt();

    if (c == 'l')
    {
      e.doit = false;
      if (umschalt)
        alleGelesen();
      else
        setGelesen(u,!strg);
    }
    else if (c == 'g' && this.spalteGeprueft)
    {
      e.doit = false;
      setGeprueft(u,!strg);
    }
  }

  /**
   * Kontextmenue (rechte Maustaste bzw. Menue-Taste) auf der Umsatzliste - in grosser Schrift.
   */
  private void kontextmenue()
  {
    this.tabelle.addListener(SWT.MenuDetect,e -> {
      e.doit = false; // kein Menue des Betriebssystems

      // Zeile unter der Maus auswaehlen (programmatisch - das markiert sie nicht als gelesen)
      if (e.detail != SWT.MENU_KEYBOARD)
      {
        TableItem it = tabelle.getItem(tabelle.toControl(e.x,e.y));
        if (it != null)
          tabelle.setSelection(it);
      }
      menueZeigen(e.x,e.y);
    });
  }

  /**
   * Baut das Kontextmenue auf und zeigt es an der angegebenen Bildschirmposition.
   */
  void menueZeigen(int x, int y)
  {
    if (this.menue != null)
      this.menue.schliessen();

    final Umsatz u = getAusgewaehlt();
    boolean neu = u != null && istNeu(u);

    GrossesMenue m = new GrossesMenue(this.tabelle);
    m.eintrag("Als gelesen markieren","Alt+L",u != null && neu,() -> setGelesen(u,true));
    m.eintrag("Als ungelesen markieren","Strg+Alt+L",u != null && !neu,() -> setGelesen(u,false));
    m.eintrag("Alle als gelesen markieren (alle Konten)","Umschalt+Alt+L",true,() -> alleGelesen());

    if (this.spalteGeprueft)
    {
      boolean geprueft = false;
      try
      {
        geprueft = u != null && u.hasFlag(Umsatz.FLAG_CHECKED);
      }
      catch (Exception ex)
      {
        // ignorieren
      }
      m.trenner();
      m.eintrag("Als geprüft markieren","Alt+G",u != null && !geprueft,() -> setGeprueft(u,true));
      m.eintrag("Als ungeprüft markieren","Strg+Alt+G",u != null && geprueft,() -> setGeprueft(u,false));
    }

    m.trenner();
    m.eintrag("Alle Einzelheiten anzeigen","Doppelklick",u != null,() -> details());

    this.menue = m;
    m.zeigen(x,y);
  }

  /**
   * @return das zuletzt geoeffnete Kontextmenue (fuer Tests) oder NULL.
   */
  GrossesMenue getMenue()
  {
    return this.menue;
  }

  /**
   * Beendet das Programm nach einer Rueckfrage.
   */
  private void beenden()
  {
    if (bitteWarten())
      return;
    if (!GrosserDialog.frage("Programm schließen","Möchten Sie das Programm jetzt beenden?","Ja, beenden","Nein, weiter"))
      return;
    Application.getController().shutDown();
  }

  /**
   * @return Anzahl der aktiven Konten, die bei der Bank abgerufen werden koennen (keine Offline-Konten).
   */
  private static int anzahlOnlineKonten()
  {
    try
    {
      return KontoUtil.getKonten(KontoFilter.ONLINE).size();
    }
    catch (Exception e)
    {
      Logger.warn("unable to count online accounts: " + e);
      return 2; // im Zweifel alle Knoepfe anzeigen
    }
  }

  /**
   * Aktualisiert den Briefumschlag (rote Zahl = ungelesene Nachrichten der Bank).
   */
  private void briefAktualisieren()
  {
    if (this.brief == null || this.brief.isDisposed())
      return;
    int n = NachrichtenDialog.anzahlUngelesen();
    this.brief.setImage(Stil.bildBrief(n));
    this.brief.setToolTipText(n > 0 ? "Nachrichten der Bank (" + n + " neu)" : "Nachrichten der Bank");
  }

  @Override
  public boolean canBookmark()
  {
    return false; // kein Lesezeichen-Stern in der Titelzeile
  }

  @Override
  public boolean canAttach()
  {
    return false; // keine Bueroklammer in der Titelzeile
  }

  /**
   * Liefert einen gut lesbaren Verwendungszweck (ohne SEPA-Kuerzel wie EREF+, MREF+).
   */
  static String zweck(Umsatz u) throws RemoteException
  {
    String s = VerwendungszweckUtil.getTag(u,Tag.SVWZ);
    if (s == null || s.trim().length() == 0)
      s = VerwendungszweckUtil.toString(u);
    return nichtNull(s);
  }

  static String nichtNull(String s)
  {
    return s != null ? s.trim() : "";
  }

  /**
   * Zeigt alle Details des ausgewaehlten Umsatzes in einem grossen Fenster an.
   */
  private void details()
  {
    int i = this.tabelle.getSelectionIndex();
    if (i < 0 || i >= this.umsaetze.size())
      return;
    Umsatz u = this.umsaetze.get(i);
    try
    {
      double betrag = u.getBetrag();
      StringBuilder sb = new StringBuilder();
      sb.append("Datum:  ").append(u.getDatum() != null ? HBCI.DATEFORMAT.format(u.getDatum()) : "").append("\n\n");
      sb.append(betrag < 0 ? "An:  " : "Von:  ").append(nichtNull(u.getGegenkontoName())).append("\n");
      String iban = u.getGegenkontoNummer();
      if (iban != null && iban.length() > 0)
        sb.append("IBAN:  ").append(iban).append("\n");
      sb.append("\nBetrag:  ").append(GELD.format(betrag)).append(" €\n\n");
      sb.append("Verwendungszweck:\n").append(nichtNull(VerwendungszweckUtil.toString(u,"\n")));
      if (u.hasFlag(Umsatz.FLAG_NOTBOOKED))
        sb.append("\n\nHinweis: Dieser Umsatz ist von der Bank nur vorgemerkt und noch nicht endgültig gebucht.");
      GrosserDialog.mitteilung(betrag < 0 ? "Ausgabe" : "Eingang",sb.toString());
    }
    catch (Exception e)
    {
      Logger.error("unable to show details",e);
    }
  }

  /**
   * Wird benachrichtigt, wenn ein Bank-Vorgang beendet ist und laedt dann die Liste neu.
   */
  private class SyncListener implements MessageConsumer
  {
    /**
     * true: hoert auf das Ende der gesamten Synchronisierung (Abruf aller Konten,
     * ggf. ueber mehrere Zugangsverfahren). false: hoert auf das Ende eines einzelnen
     * Vorgangs (ein Konto, Ueberweisung).
     */
    private boolean gesamt = false;

    private SyncListener(boolean gesamt)
    {
      this.gesamt = gesamt;
    }

    @Override
    public Class[] getExpectedMessageTypes()
    {
      return new Class[]{QueryMessage.class};
    }

    @Override
    public void handleMessage(Message message) throws Exception
    {
      Object data = ((QueryMessage) message).getData();
      if (!(data instanceof Integer))
        return;
      final int s = ((Integer) data).intValue();
      if (s != ProgressMonitor.STATUS_DONE && s != ProgressMonitor.STATUS_ERROR && s != ProgressMonitor.STATUS_CANCEL)
        return;

      GUI.getDisplay().asyncExec(() -> {
        boolean alleKonten = "alle".equals(letzteAktion);
        suchIndex = null; // es koennen neue Umsaetze dazugekommen sein

        // Beim Abruf aller Konten zaehlt nur das Gesamt-Ende, sonst nur das Einzel-Ende
        if (alleKonten != gesamt)
          return;

        if (alleKonten)
        {
          letzteAktion = null;
          BankProtokoll.setSammeln(false);
          int fehler = FehlerWeiter.getFehler();
          FehlerWeiter.deaktivieren();

          // Bei STATUS_ERROR ist (zusaetzlich) der zuletzt abgerufene Teil gescheitert
          if (s == ProgressMonitor.STATUS_ERROR)
            fehler++;

          if (s == ProgressMonitor.STATUS_CANCEL)
          {
            setStatus("Der Vorgang wurde abgebrochen.",Stil.grau());
          }
          else if (fehler > 0)
          {
            if (einKonto)
              setStatus("Die Umsätze konnten leider nicht abgerufen werden. Einzelheiten unter „Details ...“.",Stil.rot());
            else
              setStatus((fehler == 1 ? "Ein Konto konnte" : fehler + " Konten konnten") + " nicht abgerufen werden. Einzelheiten unter „Details ...“.",Stil.rot());
          }
          else
          {
            String text = einKonto ? "Die Umsätze sind jetzt auf dem neuesten Stand." : "Alle Konten sind jetzt auf dem neuesten Stand.";
            int nachher = AlleKontenAbrufen.anzahlKontoauszuege();
            if (auszuegeVorher >= 0 && nachher > auszuegeVorher)
            {
              int neu = nachher - auszuegeVorher;
              text += neu == 1 ? " 1 neuer Kontoauszug." : " " + neu + " neue Kontoauszüge.";
            }
            setStatus(text,Stil.gruen());
          }
          aktualisieren();
          return;
        }

        boolean ueb = "ueberweisung".equals(letzteAktion);
        letzteAktion = null;
        if (s == ProgressMonitor.STATUS_DONE)
          setStatus(ueb ? "Die Überweisung wurde erfolgreich an die Bank übermittelt." : "Die Umsätze sind jetzt auf dem neuesten Stand.",Stil.gruen());
        else if (s == ProgressMonitor.STATUS_CANCEL)
          setStatus("Der Vorgang wurde abgebrochen.",Stil.grau());
        else
          setStatus(ueb ? "Die Überweisung konnte leider nicht ausgeführt werden." : "Die Umsätze konnten leider nicht abgerufen werden.",Stil.rot());
        aktualisieren();
      });
    }

    @Override
    public boolean autoRegister()
    {
      return false;
    }
  }
}
