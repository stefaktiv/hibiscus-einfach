/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import de.willuhn.jameica.gui.dialogs.AbstractDialog;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.Color;
import de.willuhn.jameica.hbci.SynchronizeOptions;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.system.OperationCanceledException;

/** Konten zum Ankreuzen, fuer die Bloecke der Startseite und zum Ausblenden. */
class Kontenwahl extends AbstractDialog<Object>
{
  private static final String WEG = "ausgeblendet";
  /** Konten, deren Abruf beim Ausblenden abgeschaltet wurde, jeweils mit den alten Einstellungen. */
  private static final String ABRUF = "abruf.";

  private final List<Konto> konten;
  /** Vorher die angekreuzten Konten, nach dem Schliessen die neue Auswahl. */
  List<String> ids;
  /** true, wenn der Dialog nach einem Namen fragt. */
  boolean fragen;
  /** true, wenn die Liste zeigt, in welchem Block ein Konto steht. */
  boolean bloecke;
  boolean leerErlaubt;
  String name;
  String hinweis;
  /** Text einer zusaetzlichen Auswahl oder null. */
  String haken;
  boolean gesetzt = true;

  Kontenwahl(String titel, List<Konto> konten, List<String> ids)
  {
    super(POSITION_CENTER);
    setTitle(titel);
    setSize(560, 480);
    this.konten = konten;
    this.ids = ids;
  }

  static boolean ausgeblendet(Konto k) throws Exception
  {
    return Arrays.asList(WisoAnsicht.EINSTELLUNGEN.getList(WEG, new String[0])).contains(k.getID());
  }

  static List<Konto> ausgeblendete() throws Exception
  {
    List<Konto> l = new ArrayList<>();
    for (Konto k : KontoUtil.getKonten(KontoFilter.ACTIVE))
      if (ausgeblendet(k))
        l.add(k);
    return l;
  }

  /** @param ohneAbruf true, wenn Hibiscus die ausgeblendeten Konten auch nicht mehr abrufen soll. */
  static void ausblenden(List<Konto> alle, List<String> weg, boolean ohneAbruf) throws Exception
  {
    WisoAnsicht.EINSTELLUNGEN.setAttribute(WEG, weg.toArray(new String[0]));
    for (Konto k : alle)
    {
      String merker = ABRUF + k.getID();
      String alt = WisoAnsicht.EINSTELLUNGEN.getString(merker, null);
      SynchronizeOptions o = new SynchronizeOptions(k);
      if (weg.contains(k.getID()) && ohneAbruf)
      {
        if (!o.getSyncSaldo() && !o.getSyncKontoauszuege())
          continue;
        WisoAnsicht.EINSTELLUNGEN.setAttribute(merker, o.getSyncSaldo() + "," + o.getSyncKontoauszuege());
        o.setSyncSaldo(false);
        o.setSyncKontoauszuege(false);
      }
      else if (alt != null)
      {
        // Wieder wie vor dem Ausblenden
        o.setSyncSaldo(alt.startsWith("true"));
        o.setSyncKontoauszuege(alt.endsWith("true"));
        WisoAnsicht.EINSTELLUNGEN.setAttribute(merker, (String) null);
      }
    }
  }

  @Override
  protected Object getData()
  {
    return null;
  }

  @Override
  protected void paint(Composite parent) throws Exception
  {
    Composite c = new Composite(parent, SWT.NONE);
    c.setLayout(new GridLayout(2, false));
    c.setLayoutData(new GridData(GridData.FILL_BOTH));
    Label h = new Label(c, SWT.WRAP);
    h.setText(hinweis);
    GridData d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 2;
    d.widthHint = 500;
    h.setLayoutData(d);
    Text n = null;
    if (fragen)
    {
      new Label(c, SWT.NONE).setText("Name des Blocks");
      n = new Text(c, SWT.BORDER);
      n.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
    }
    Table t = new Table(c, SWT.CHECK | SWT.BORDER | SWT.V_SCROLL | SWT.FULL_SELECTION);
    t.setHeaderVisible(bloecke);
    d = new GridData(GridData.FILL_BOTH);
    d.horizontalSpan = 2;
    d.heightHint = 200;
    t.setLayoutData(d);
    for (String s : new String[] { "Konto", "Block", "Abruf" })
      new TableColumn(t, SWT.NONE).setText(s);
    for (Konto k : konten)
    {
      TableItem i = new TableItem(t, SWT.NONE);
      SynchronizeOptions o = new SynchronizeOptions(k);
      i.setText(new String[] { Startseite.name(k), Hilfe.leer(k.getKategorie()), o.getSyncSaldo() || o.getSyncKontoauszuege() ? "ja" : "nein" });
      i.setData(k.getID());
      i.setChecked(ids.contains(k.getID()));
    }
    for (TableColumn s : t.getColumns())
      s.pack();
    Button b2 = null;
    if (haken != null)
    {
      b2 = new Button(c, SWT.CHECK);
      b2.setText(haken);
      b2.setSelection(true);
      d = new GridData(GridData.FILL_HORIZONTAL);
      d.horizontalSpan = 2;
      b2.setLayoutData(d);
    }
    Label fehler = new Label(c, SWT.WRAP);
    fehler.setForeground(Color.ERROR.getSWTColor());
    d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 2;
    fehler.setLayoutData(d);

    Text eingabe = n;
    Button zusatz = b2;
    ButtonArea b = new ButtonArea();
    b.addButton("Übernehmen", x -> {
      List<String> l = new ArrayList<>();
      for (TableItem i : t.getItems())
        if (i.getChecked())
          l.add((String) i.getData());
      String s = eingabe == null ? "" : eingabe.getText().trim();
      if (eingabe != null && (s.isEmpty() || s.equalsIgnoreCase(Startseite.OHNE) || s.startsWith(Saldoblock.VORSATZ)))
        fehler.setText(s.isEmpty() ? "Bitte einen Namen eingeben." : "Bitte einen anderen Namen eingeben.");
      else if (l.isEmpty() && !leerErlaubt)
        fehler.setText("Bitte mindestens ein Konto ankreuzen.");
      else
      {
        ids = l;
        name = s;
        gesetzt = zusatz != null && zusatz.getSelection();
        close();
      }
    }, null, true, "ok.png");
    b.addButton("Abbrechen", x -> {
      throw new OperationCanceledException();
    }, null, false, "process-stop.png");
    b.paint(parent);
  }
}
