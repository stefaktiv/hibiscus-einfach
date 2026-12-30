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
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.hbci.HBCIProperties;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.AuslandsUeberweisung;
import de.willuhn.jameica.hbci.rmi.HibiscusAddress;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.synchronize.SynchronizeBackend;
import de.willuhn.jameica.hbci.synchronize.SynchronizeEngine;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJob;
import de.willuhn.jameica.hbci.synchronize.jobs.SynchronizeJobSepaUeberweisung;
import de.willuhn.jameica.services.BeanService;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Einfache Ueberweisungsmaske mit grossen Eingabefeldern.
 * Erwartet das Auftraggeber-Konto als Context.
 */
public class UeberweisungView extends AbstractView
{
  private Konto konto              = null;
  private List<HibiscusAddress> adressen = new ArrayList<HibiscusAddress>();

  /** Vorschlagsliste unter dem Empfaengerfeld. */
  /** Vorschlagslisten unter dem Namens- und dem IBAN-Feld. */
  private Vorschlagsliste namenListe = null;
  private Vorschlagsliste ibanListe  = null;
  /** Der aus den Vorschlaegen gewaehlte, gespeicherte Empfaenger (oder NULL). */
  private HibiscusAddress gewaehlt = null;
  /** true, waehrend wir selbst Text in Felder schreiben (keine Vorschlaege ausloesen). */
  private boolean programmatisch   = false;
  private final static int MAX_VORSCHLAEGE = 8;
  private Text name                = null;
  private Text iban                = null;
  private Label bank               = null;
  /** Angezeigter Bank-Hinweis im Klartext (die Beschriftung selbst enthaelt "&" verdoppelt). */
  private String bankText          = "";
  private Text betrag              = null;
  private Text zweck               = null;
  private Button merken            = null;

  private String bic               = null;

  @Override
  public void bind() throws Exception
  {
    this.konto = (Konto) getCurrentObject();
    GUI.getView().setTitle("Überweisung veranlassen");
    Modus.titelKnoepfeAusblenden();

    Composite root = new Composite(getParent(),SWT.NONE);
    GridLayout gl = new GridLayout(2,false);
    gl.marginWidth = 15;
    gl.marginHeight = 10;
    gl.verticalSpacing = 12;
    gl.horizontalSpacing = 15;
    root.setLayout(gl);
    root.setLayoutData(new GridData(GridData.FILL_BOTH));

    Label ueberschrift = Stil.label(root,"Neue Überweisung",Stil.gross());
    GridData gdU = new GridData(GridData.FILL_HORIZONTAL);
    gdU.horizontalSpan = 2;
    ueberschrift.setLayoutData(gdU);

    // Von Konto
    Stil.label(root,"Von meinem Konto:",Stil.fett());
    Stil.label(root,HauptView.kontoName(this.konto),Stil.normal()).setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    // Empfaenger: EIN Feld. Beim Tippen werden passende gespeicherte Empfaenger
    // direkt darunter vorgeschlagen (wie im Online-Banking der Banken).
    ladeAdressen();
    Stil.label(root,"Empfänger:",Stil.fett());
    this.name = feld(root,HBCIProperties.HBCI_TRANSFER_NAME_MAXLENGTH);
    if (!this.adressen.isEmpty())
      this.name.setMessage("Name eingeben – gespeicherte Empfänger werden vorgeschlagen");

    // Vorschlagsliste direkt unter dem Namensfeld
    this.namenListe = new Vorschlagsliste(root,this.name,false);

    this.name.addListener(SWT.Modify,e -> {
      if (this.programmatisch)
        return;
      // Selbst getippt: kein gespeicherter Empfaenger (mehr) gewaehlt
      if (this.gewaehlt != null)
      {
        this.gewaehlt = null;
        this.merken.setEnabled(true);
        this.merken.setSelection(true);
      }
      this.namenListe.suchen();
    });

    // IBAN
    Stil.label(root,"IBAN des Empfängers:",Stil.fett());
    this.iban = feld(root,HBCIProperties.HBCI_IBAN_MAXLENGTH + 8);
    if (!this.adressen.isEmpty())
      this.iban.setMessage("IBAN eingeben – gespeicherte Empfänger werden vorgeschlagen");
    this.iban.addListener(SWT.Modify,e -> pruefeIban());

    // Vorschlagsliste direkt unter dem IBAN-Feld: auch beim Tippen der IBAN werden
    // bekannte Empfaenger vorgeschlagen
    this.ibanListe = new Vorschlagsliste(root,this.iban,true);
    this.iban.addListener(SWT.Modify,e -> {
      if (this.programmatisch)
        return;
      if (this.gewaehlt != null)
      {
        this.gewaehlt = null;
        this.merken.setEnabled(true);
        this.merken.setSelection(true);
      }
      this.ibanListe.suchen();
    });

    new Label(root,SWT.NONE);
    this.bank = Stil.label(root,"",Stil.normal());
    this.bank.setForeground(Stil.grau());
    this.bank.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    // Betrag
    Stil.label(root,"Betrag in Euro:",Stil.fett());
    this.betrag = new Text(root,SWT.BORDER | SWT.SINGLE);
    this.betrag.setFont(Stil.gross());
    this.betrag.setTextLimit(15);
    GridData gdB = new GridData();
    gdB.widthHint = Stil.getGroesse() * 14;
    this.betrag.setLayoutData(gdB);

    // Verwendungszweck
    Stil.label(root,"Verwendungszweck:",Stil.fett());
    this.zweck = feld(root,HBCIProperties.HBCI_SEPATRANSFER_USAGE_MAXLENGTH);

    // Merken
    new Label(root,SWT.NONE);
    this.merken = new Button(root,SWT.CHECK);
    this.merken.setText("Empfänger für das nächste Mal merken");
    this.merken.setFont(Stil.normal());
    this.merken.setSelection(true);

    // Knoepfe
    Composite knoepfe = new Composite(root,SWT.NONE);
    GridLayout gl2 = new GridLayout(2,true);
    gl2.horizontalSpacing = 20;
    knoepfe.setLayout(gl2);
    GridData gdK = new GridData(GridData.FILL_HORIZONTAL);
    gdK.horizontalSpan = 2;
    gdK.verticalIndent = 20;
    knoepfe.setLayoutData(gdK);

    Button abbrechen = Stil.knopf(knoepfe,"Abbrechen");
    abbrechen.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        GUI.startView(HauptView.class,null);
      }
    });

    Button weiter = Stil.knopf(knoepfe,"Weiter: Angaben prüfen");
    weiter.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        weiter();
      }
    });

    // Enter springt ins naechste Feld, Enter im Verwendungszweck prueft die Angaben.
    // (Die Vorschlagslisten haben Vorrang: Waehlt man dort mit Enter einen Eintrag,
    // setzen sie e.doit = false und es wird hier nicht gesprungen.)
    enterSpringt(this.name,() -> this.iban.setFocus());
    enterSpringt(this.iban,() -> this.betrag.setFocus());
    enterSpringt(this.betrag,() -> this.zweck.setFocus());
    enterSpringt(this.zweck,() -> weiter());

    this.name.setFocus();
  }

  /**
   * Bei Enter im Feld die angegebene Aktion ausfuehren.
   */
  private void enterSpringt(Text feld, Runnable aktion)
  {
    feld.addListener(SWT.KeyDown,e -> {
      if (!e.doit || (e.keyCode != SWT.CR && e.keyCode != SWT.KEYPAD_CR))
        return;
      e.doit = false;
      aktion.run();
    });
  }

  private Text feld(Composite parent, int limit)
  {
    Text t = new Text(parent,SWT.BORDER | SWT.SINGLE);
    t.setFont(Stil.normal());
    t.setTextLimit(limit);
    t.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    return t;
  }

  /**
   * Laedt die Adressen aus dem Hibiscus-Adressbuch, die eine IBAN besitzen.
   */
  private void ladeAdressen()
  {
    try
    {
      DBIterator list = Settings.getDBService().createList(HibiscusAddress.class);
      list.setOrder("ORDER BY LOWER(name)");
      while (list.hasNext())
      {
        HibiscusAddress a = (HibiscusAddress) list.next();
        if (a.getIban() != null && a.getIban().trim().length() > 0)
          this.adressen.add(a);
      }
    }
    catch (Exception e)
    {
      Logger.error("unable to load addresses",e);
    }
  }

  /**
   * Vorschlagsliste mit gespeicherten Empfaengern direkt unter einem Eingabefeld
   * (Namens- oder IBAN-Feld). Sie steht in der Seite selbst (kein Popup-Fenster,
   * das dem Feld beim Tippen den Fokus wegnehmen wuerde).
   * Bedienung: Klick, Pfeiltasten + Enter; ESC oder Verlassen des Feldes schliesst sie.
   */
  private class Vorschlagsliste
  {
    private final Text feld;
    private final boolean ibanSuche;
    private final Table table;
    private final Label platz;
    private final List<HibiscusAddress> treffer = new ArrayList<HibiscusAddress>();

    /**
     * Muss direkt nach dem Eingabefeld erzeugt werden (zweispaltiges Formular).
     * @param root das Formular.
     * @param feld das Eingabefeld.
     * @param ibanSuche true: Suche in der IBAN; false: Suche im Namen (und ab 4 Zeichen auch in der IBAN).
     */
    private Vorschlagsliste(Composite root, Text feld, boolean ibanSuche)
    {
      this.feld = feld;
      this.ibanSuche = ibanSuche;

      // Platzhalter in der linken Spalte - wird immer zusammen mit der Liste ein-/ausgeblendet,
      // sonst verrutscht das zweispaltige Formular um eine Zelle
      this.platz = new Label(root,SWT.NONE);
      GridData gdP = new GridData();
      gdP.exclude = true;
      this.platz.setLayoutData(gdP);
      this.platz.setVisible(false);

      this.table = new Table(root,SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
      this.table.setFont(Stil.normal());
      this.table.setLinesVisible(false);
      this.table.setHeaderVisible(false);
      new TableColumn(this.table,SWT.LEFT);
      GridData gdV = new GridData(GridData.FILL_HORIZONTAL);
      gdV.exclude = true;
      this.table.setLayoutData(gdV);
      this.table.setVisible(false);

      this.table.addListener(SWT.MouseUp,e -> waehlen());
      this.table.addListener(SWT.DefaultSelection,e -> waehlen());
      this.feld.addListener(SWT.KeyDown,e -> taste(e));
      // Feld verlassen -> Liste schliessen (ausser man klickt gerade in die Liste)
      this.feld.addListener(SWT.FocusOut,e -> GUI.getDisplay().asyncExec(() -> {
        if (!this.table.isDisposed() && !this.table.isFocusControl())
          ausblenden();
      }));
    }

    private void waehlen()
    {
      int i = this.table.getSelectionIndex();
      if (i >= 0 && i < this.treffer.size())
        uebernehmen(this.treffer.get(i));
    }

    /**
     * Sucht passende gespeicherte Empfaenger zum Inhalt des Feldes und zeigt sie an.
     */
    private void suchen()
    {
      String q = this.feld.getText().trim().toLowerCase();
      String qIban = q.replaceAll("\\s","");
      this.treffer.clear();

      for (HibiscusAddress a : adressen)
      {
        if (this.treffer.size() >= MAX_VORSCHLAEGE)
          break;
        try
        {
          String n = HauptView.nichtNull(a.getName()).toLowerCase();
          String i = HauptView.nichtNull(a.getIban()).replaceAll("\\s","").toLowerCase();
          boolean passt;
          if (this.ibanSuche)
          {
            // IBAN: ab 4 Zeichen am Anfang, ab 6 Zeichen auch mitten in der IBAN (z.B. Kontonummer)
            passt = (qIban.length() >= 4 && i.startsWith(qIban)) || (qIban.length() >= 6 && i.contains(qIban));
          }
          else
          {
            // Name: auch mitten im Wort; ab 4 Zeichen zusaetzlich in der IBAN
            passt = q.length() > 0 && (n.contains(q) || (qIban.length() >= 4 && i.contains(qIban)));
          }
          if (passt && !doppelt(n,i))
            this.treffer.add(a);
        }
        catch (RemoteException re)
        {
          Logger.warn("unable to read address: " + re);
        }
      }

      this.table.removeAll();
      for (HibiscusAddress a : this.treffer)
      {
        try
        {
          TableItem it = new TableItem(this.table,SWT.NONE);
          it.setText(HauptView.nichtNull(a.getName()) + "     –     " + HBCIProperties.formatIban(a.getIban()));
        }
        catch (RemoteException re)
        {
          Logger.warn("unable to show address: " + re);
        }
      }
      if (this.treffer.isEmpty())
      {
        ausblenden();
        return;
      }
      GridData gd = (GridData) this.table.getLayoutData();
      this.table.getColumn(0).setWidth(Math.max(this.feld.getSize().x - 6,Stil.getGroesse() * 30));
      gd.heightHint = this.table.getItemHeight() * this.treffer.size() + 4;
      zeigen(true);
    }

    /**
     * @return true, wenn ein Empfaenger mit gleichem Namen und gleicher IBAN schon vorgeschlagen wird
     * (Adressbuecher enthalten manchmal doppelte Eintraege).
     */
    private boolean doppelt(String name, String iban)
    {
      for (HibiscusAddress t : this.treffer)
      {
        try
        {
          if (HauptView.nichtNull(t.getName()).toLowerCase().equals(name) &&
              HauptView.nichtNull(t.getIban()).replaceAll("\\s","").toLowerCase().equals(iban))
            return true;
        }
        catch (RemoteException re)
        {
          // ignorieren
        }
      }
      return false;
    }

    /**
     * Blendet die Liste aus (ohne neu zu suchen).
     */
    private void ausblenden()
    {
      this.treffer.clear();
      if (this.table.isDisposed())
        return;
      this.table.removeAll();
      zeigen(false);
    }

    private void zeigen(boolean sichtbar)
    {
      if (this.table.getVisible() == sichtbar && ((GridData) this.table.getLayoutData()).exclude == !sichtbar && !sichtbar)
        return;
      this.table.setVisible(sichtbar);
      ((GridData) this.table.getLayoutData()).exclude = !sichtbar;
      this.platz.setVisible(sichtbar);
      ((GridData) this.platz.getLayoutData()).exclude = !sichtbar;
      this.table.getParent().layout(true,true);
    }

    /**
     * Pfeiltasten, Enter und ESC im Feld steuern die Liste.
     */
    private void taste(org.eclipse.swt.widgets.Event e)
    {
      if (!this.table.isVisible() || this.treffer.isEmpty())
        return;
      int i = this.table.getSelectionIndex();
      if (e.keyCode == SWT.ARROW_DOWN)
      {
        this.table.setSelection(Math.min(i + 1,this.treffer.size() - 1));
        e.doit = false;
      }
      else if (e.keyCode == SWT.ARROW_UP)
      {
        this.table.setSelection(Math.max(i - 1,0));
        e.doit = false;
      }
      else if ((e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR) && i >= 0)
      {
        waehlen();
        e.doit = false;
      }
      else if (e.keyCode == SWT.ESC)
      {
        ausblenden();
        e.doit = false;
      }
    }

  }

  /**
   * Uebernimmt einen gespeicherten Empfaenger in die Eingabefelder.
   */
  private void uebernehmen(HibiscusAddress a)
  {
    if (a == null)
      return;
    try
    {
      this.programmatisch = true;
      this.name.setText(HauptView.nichtNull(a.getName()));
      this.iban.setText(HBCIProperties.formatIban(a.getIban()));
      if (a.getBic() != null && a.getBic().trim().length() > 0)
        this.bic = a.getBic().trim();
      this.gewaehlt = a;
      this.merken.setSelection(false);
      this.merken.setEnabled(false); // ist ja schon gespeichert
    }
    catch (RemoteException re)
    {
      Logger.error("unable to apply address",re);
    }
    finally
    {
      this.programmatisch = false;
    }
    this.namenListe.ausblenden();
    this.ibanListe.ausblenden();
    this.betrag.setFocus();
  }

  /**
   * Liefert die eingegebene IBAN ohne Leerzeichen in Grossbuchstaben.
   */
  private String getIban()
  {
    return this.iban.getText().replaceAll("\\s","").toUpperCase();
  }

  /**
   * Prueft die IBAN waehrend der Eingabe und zeigt den Namen der Bank an.
   */
  private void pruefeIban()
  {
    this.bic = null;
    String s = getIban();
    if (s.length() < 15)
    {
      this.bankText = "";
      this.bank.setText("");
      return;
    }
    if (!IbanHilfe.gueltig(s))
    {
      zeigeBank("Die IBAN scheint nicht zu stimmen. Bitte prüfen.",Stil.rot());
      return;
    }
    IbanHilfe.Bank bank = IbanHilfe.bank(s);
    this.bic = bank.bic;
    if (bank.name != null)
      zeigeBank("Bank: " + bank.name,Stil.gruen());
    else
      zeigeBank("IBAN ist gültig.",Stil.gruen());
  }

  private void zeigeBank(String text, org.eclipse.swt.graphics.Color farbe)
  {
    this.bankText = text != null ? text : "";
    this.bank.setText(Stil.ohneKuerzel(this.bankText));
    this.bank.setForeground(farbe);
    this.bank.getParent().layout(true);
  }

  /**
   * Wandelt den eingegebenen Betrag in eine Zahl um.
   * Erlaubt sind z.B. "12", "12,5", "1.234,56" und "12.50".
   * @return Betrag oder NaN, wenn ungueltig.
   */
  private double getBetrag()
  {
    String s = this.betrag.getText().replace("€","").replace("EUR","").trim();
    if (s.length() == 0)
      return Double.NaN;

    // "12.50" (Punkt als Dezimaltrenner) zulassen, wenn kein Komma vorhanden ist und
    // nach dem Punkt genau 1 oder 2 Ziffern folgen.
    if (s.indexOf(',') == -1 && s.matches(".*\\.\\d{1,2}"))
      s = s.replace('.',',');

    try
    {
      return HauptView.GELD.parse(s).doubleValue();
    }
    catch (ParseException e)
    {
      return Double.NaN;
    }
  }

  /**
   * Prueft die Eingaben, zeigt eine Zusammenfassung und fuehrt nach Bestaetigung aus.
   */
  private void weiter()
  {
    String n = this.name.getText().trim();
    String i = getIban();
    String z = this.zweck.getText().trim();
    double b = getBetrag();

    // Name und Verwendungszweck gehen SO an die Bank, wie sie eingegeben wurden - Umlaute, "ß"
    // und "&" sind bei SEPA erlaubt. Frueher wurden sie hier umgewandelt ("ü" -> "ue", "&" -> "+").
    // Das hat den Namensabgleich der Bank (Verification of Payee) unnoetig erschwert.
    // Angeglichen werden nur typografische Zeichen, die beim Tippen/Kopieren entstehen.
    n = bankTauglich(n);
    z = bankTauglich(z);

    if (n.length() == 0)
    {
      fehler("Bitte geben Sie den Namen des Empfängers ein.",this.name);
      return;
    }
    String falschN = ungueltigeZeichen(n);
    if (falschN.length() > 0)
    {
      fehler("Diese Zeichen sind im Namen des Empfängers leider nicht erlaubt:\n\n      " + falschN + "\n\nBitte lassen Sie sie weg.",this.name);
      return;
    }
    String falschZ = ungueltigeZeichen(z);
    if (falschZ.length() > 0)
    {
      fehler("Diese Zeichen sind im Verwendungszweck leider nicht erlaubt:\n\n      " + falschZ + "\n\nBitte lassen Sie sie weg.",this.zweck);
      return;
    }
    if (i.length() == 0)
    {
      fehler("Bitte geben Sie die IBAN des Empfängers ein.\n\nSie finden die IBAN zum Beispiel auf der Rechnung.",this.iban);
      return;
    }
    if (!IbanHilfe.gueltig(i))
    {
      fehler("Die IBAN ist nicht korrekt.\n\nBitte vergleichen Sie jede Stelle noch einmal genau mit der Vorlage.",this.iban);
      return;
    }
    if (Double.isNaN(b) || b <= 0)
    {
      fehler("Bitte geben Sie einen gültigen Betrag ein, zum Beispiel: 25,00",this.betrag);
      return;
    }
    if (b >= 1000000)
    {
      fehler("Der Betrag ist zu hoch.",this.betrag);
      return;
    }

    ////////////////////////////////////////////////////////////////
    // Zusammenfassung
    String betragText = HauptView.GELD.format(b) + " €";
    StringBuilder sb = new StringBuilder();
    sb.append("An:   ").append(n).append("\n");
    sb.append("IBAN:  ").append(HBCIProperties.formatIban(i)).append("\n");
    if (this.bankText.startsWith("Bank:"))
      sb.append(this.bankText).append("\n");
    sb.append("\nBetrag:   ").append(betragText).append("\n");
    if (echtzeit())
      sb.append("Art:   Echtzeitüberweisung (das Geld ist in wenigen Sekunden da)\n");
    sb.append("\n");
    sb.append("Verwendungszweck:   ").append(z.length() > 0 ? z : "(keiner)").append("\n\n");
    sb.append("Sind alle Angaben richtig?");

    if (!GrosserDialog.frage("Bitte prüfen Sie die Überweisung",sb.toString(),"Ja, Überweisung senden","Nein, noch ändern"))
      return;

    // Zusaetzliche Sicherheitsabfrage bei hohen Betraegen (Limit aus den Hibiscus-Einstellungen)
    double limit = Settings.getUeberweisungLimit();
    if (limit > 0 && b > limit)
    {
      if (!GrosserDialog.frage("Achtung: hoher Betrag",
          "Sie möchten " + betragText + " überweisen.\n\n" +
          "Das ist mehr als üblich. Bitte überweisen Sie niemals Geld, wenn Sie am Telefon, per E-Mail oder SMS dazu gedrängt werden.\n\n" +
          "Möchten Sie die Überweisung wirklich ausführen?",
          "Ja, wirklich überweisen","Nein, abbrechen"))
        return;
    }

    ausfuehren(n,i,b,z);
  }

  private void fehler(String text, Text feld)
  {
    GrosserDialog.mitteilung("Bitte prüfen",text);
    if (feld != null && !feld.isDisposed())
      feld.setFocus();
  }

  /**
   * Legt die Ueberweisung in Hibiscus an und sendet sie an die Bank.
   */
  private void ausfuehren(String n, String i, double b, String z)
  {
    AuslandsUeberweisung u = null;
    try
    {
      u = (AuslandsUeberweisung) Settings.getDBService().createObject(AuslandsUeberweisung.class,null);
      u.setKonto(this.konto);
      u.setGegenkontoName(n);
      u.setGegenkontoNummer(i);
      if (this.bic != null && this.bic.length() > 0)
        u.setGegenkontoBLZ(this.bic);
      u.setBetrag(b);
      u.setZweck(z);
      u.setTermin(new Date());
      // Ausdruecklich festlegen: normale Ueberweisung, Echtzeit nur, wenn der Helfer es eingestellt hat.
      // (Hibiscus' eigene Maske legt neue Ueberweisungen seit 2.12 standardmaessig als Echtzeit an -
      // das scheitert bei Banken, die keine Echtzeitueberweisung anbieten.)
      u.setInstantPayment(echtzeit());
      u.store();
    }
    catch (ApplicationException ae)
    {
      GrosserDialog.mitteilung("Bitte prüfen",ae.getMessage());
      return;
    }
    catch (Exception e)
    {
      Logger.error("unable to create transfer",e);
      GrosserDialog.mitteilung("Fehler","Die Überweisung konnte nicht angelegt werden.\n\nBitte wenden Sie sich an Ihren Helfer.");
      return;
    }

    // Adresse merken
    if (this.merken.isEnabled() && this.merken.getSelection())
      adresseSpeichern(n,i);

    try
    {
      HauptView.letzteAktion = "ueberweisung";
      GUI.startView(HauptView.class,null);

      BeanService bs = Application.getBootLoader().getBootable(BeanService.class);
      SynchronizeEngine engine = bs.get(SynchronizeEngine.class);
      Class<SynchronizeJobSepaUeberweisung> type = SynchronizeJobSepaUeberweisung.class;
      SynchronizeBackend backend = engine.getBackend(type,this.konto);
      SynchronizeJob job = backend.create(type,this.konto);
      job.setContext(SynchronizeJob.CTX_ENTITY,u);
      backend.execute(Arrays.asList(job));
    }
    catch (ApplicationException ae)
    {
      HauptView.letzteAktion = null;
      GrosserDialog.mitteilung("Hinweis",ae.getMessage());
    }
    catch (Exception e)
    {
      HauptView.letzteAktion = null;
      Logger.error("unable to execute transfer",e);
      GrosserDialog.mitteilung("Fehler","Die Überweisung konnte nicht gesendet werden.\n\nBitte wenden Sie sich an Ihren Helfer.");
    }
  }

  private void adresseSpeichern(String n, String i)
  {
    try
    {
      for (HibiscusAddress a : this.adressen)
      {
        if (i.equalsIgnoreCase(HauptView.nichtNull(a.getIban()).replaceAll("\\s","")))
          return; // schon bekannt
      }
      HibiscusAddress a = (HibiscusAddress) Settings.getDBService().createObject(HibiscusAddress.class,null);
      a.setName(n);
      a.setIban(i);
      if (this.bic != null)
        a.setBic(this.bic);
      a.store();
    }
    catch (Exception e)
    {
      // Nicht schlimm - die Ueberweisung geht trotzdem raus.
      Logger.error("unable to store address",e);
    }
  }

  @Override
  public boolean canBookmark()
  {
    return false;
  }

  @Override
  public boolean canAttach()
  {
    return false;
  }

  /**
   * @return true, wenn Ueberweisungen als Echtzeitueberweisung gesendet werden sollen
   * (Einstellung {@code ueberweisung.echtzeit}, Standard: nein).
   */
  private static boolean echtzeit()
  {
    return Stil.SETTINGS.getBoolean("ueberweisung.echtzeit",false);
  }

  /**
   * Gleicht typografische Zeichen an, die beim Tippen oder Kopieren (z.B. aus einer
   * Rechnung) entstehen und von Banken nicht angenommen werden. Alles andere - auch
   * Umlaute, "ß" und "&" - bleibt unveraendert.
   * @param text der Text.
   * @return der angeglichene Text.
   */
  static String bankTauglich(String text)
  {
    if (text == null)
      return "";
    String t = text;
    for (String c : new String[]{"\u201E","\u201C","\u201D","\"","\u00AB","\u00BB","\u201A","\u2018","\u2019","\u00B4","`"})
      t = t.replace(c,"'");
    for (String c : new String[]{"\u2013","\u2014","\u2012","\u2212"})
      t = t.replace(c,"-");
    t = t.replace("\u20AC"," EUR");
    t = t.replace("\u2026","...");
    t = t.replaceAll("[\\t\\r\\n\\u00A0]"," ");
    t = t.replaceAll(" {2,}"," ");
    return t.trim();
  }

  /**
   * @return die Zeichen im Text, die bei SEPA-Ueberweisungen nicht erlaubt sind
   * (durch Leerzeichen getrennt, jedes nur einmal) - oder einen Leerstring.
   */
  static String ungueltigeZeichen(String text)
  {
    String erlaubt = HBCIProperties.HBCI_SEPA_VALIDCHARS;
    java.util.LinkedHashSet<String> falsch = new java.util.LinkedHashSet<String>();
    for (int k=0;k<text.length();++k)
    {
      char c = text.charAt(k);
      if (erlaubt.indexOf(c) < 0)
        falsch.add(String.valueOf(c));
    }
    return String.join("   ",falsch);
  }
}
