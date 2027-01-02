/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verlauf;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verlauf.Zeitraum;
import de.willuhn.jameica.gui.dialogs.AbstractDialog;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.jameica.system.OperationCanceledException;
import de.willuhn.jameica.system.Settings;
import de.willuhn.util.ApplicationException;

/** Block der Startseite mit dem gemeinsamen Kontostand der gewaehlten Konten. Es kann mehrere davon geben. */
class Saldoblock
{
  static final String VORSATZ = "verlauf.";
  private static final Settings S = WisoAnsicht.EINSTELLUNGEN;
  private static final String LISTE = "verlaeufe";

  final String id;
  String name;
  Zeitraum zeitraum;
  /** IDs der Konten, leer = alle. */
  List<String> konten;

  private Saldoblock(String id)
  {
    this.id = id;
    name = S.getString(id + ".name", "Kontosaldenverlauf");
    zeitraum = Zeitraum.von(S.getString(id + ".zeitraum", null));
    konten = liste(S.getString(id + ".konten", ""));
  }

  private static List<String> liste(String s)
  {
    List<String> l = new ArrayList<>(Arrays.asList(s.split(",")));
    l.removeIf(String::isBlank);
    return l;
  }

  /** Beim ersten Mal gibt es einen Block mit allen Konten. */
  static List<Saldoblock> alle()
  {
    List<Saldoblock> l = new ArrayList<>();
    for (String s : liste(S.getString(LISTE, VORSATZ + "1")))
      if (!s.equals("-"))
        l.add(new Saldoblock(s));
    return l;
  }

  static Saldoblock neu()
  {
    int n = 1;
    for (Saldoblock b : alle())
      n = Math.max(n, Integer.parseInt(b.id.substring(VORSATZ.length())) + 1);
    return new Saldoblock(VORSATZ + n);
  }

  private static void merken(List<String> ids)
  {
    S.setAttribute(LISTE, ids.isEmpty() ? "-" : String.join(",", ids));
  }

  private static List<String> ids()
  {
    List<String> l = new ArrayList<>();
    for (Saldoblock b : alle())
      l.add(b.id);
    return l;
  }

  void speichern()
  {
    S.setAttribute(id + ".name", name);
    S.setAttribute(id + ".zeitraum", zeitraum.name());
    S.setAttribute(id + ".konten", String.join(",", konten));
    List<String> l = ids();
    if (!l.contains(id))
      l.add(id);
    merken(l);
  }

  void entfernen()
  {
    List<String> l = ids();
    l.remove(id);
    merken(l);
    for (String s : new String[] { ".name", ".zeitraum", ".konten" })
      S.setAttribute(id + s, (String) null);
  }

  void malen(Composite c) throws Exception
  {
    LocalDate heute = LocalDate.now();
    LocalDate bis = zeitraum.bis(heute) == null ? heute : zeitraum.bis(heute);
    LocalDate von = zeitraum.von(heute);
    List<Konto> wahl = new ArrayList<>();
    for (Konto k : KontoUtil.getKonten(KontoFilter.ACTIVE))
      if (konten.isEmpty() ? !Kontenwahl.ausgeblendet(k) : konten.contains(k.getID()))
        wahl.add(k);

    List<String> namen = new ArrayList<>();
    List<String> starr = new ArrayList<>();
    Map<LocalDate, Long> bewegungen = new HashMap<>();
    LocalDate erster = null;
    long stand = 0;
    for (Konto k : wahl)
    {
      List<Buchung> l = Datenbank.bewegungen(Integer.parseInt(k.getID()));
      namen.add(Startseite.name(k));
      stand += Math.round(k.getSaldo() * 100);
      if (l.isEmpty())
        starr.add(Startseite.name(k));
      for (Buchung b : l)
      {
        bewegungen.merge(b.datum, Math.round(b.betrag * 100), Long::sum);
        if (erster == null || b.datum.isBefore(erster))
          erster = b.datum;
      }
    }
    if (von == null)
      von = erster == null || erster.isAfter(bis) ? bis.minusDays(30) : erster;
    String text = (konten.isEmpty() ? "Alle Konten" : wahl.isEmpty() ? "Keines der gewählten Konten ist noch da" : String.join(", ", namen)) + "  –  "
        + zeitraum.text;
    if (!starr.isEmpty())
      text += "\nOhne Umsätze, deshalb durchgehend mit dem heutigen Stand gerechnet: " + String.join(", ", starr);
    Label t = new Label(c, SWT.WRAP);
    t.setText(text.replace("&", "&&"));
    t.setForeground(de.willuhn.jameica.gui.util.Color.COMMENT.getSWTColor());
    GridData d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 4;
    d.widthHint = 200;
    t.setLayoutData(d);
    SaldoBild b = new SaldoBild(c, von, Verlauf.tage(stand, bewegungen, von, bis));
    d = new GridData(GridData.FILL_HORIZONTAL);
    d.horizontalSpan = 4;
    d.heightHint = 230;
    b.setLayoutData(d);
  }

  /** Name, Zeitraum und Konten. Wirft OperationCanceledException bei Abbruch. */
  void bearbeiten() throws Exception
  {
    new Dialog().open();
  }

  private class Dialog extends AbstractDialog<Object>
  {
    Dialog()
    {
      super(POSITION_CENTER);
      setTitle("Kontosaldenverlauf einstellen");
      setSize(460, 420);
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
      new Label(c, SWT.NONE).setText("Name");
      Text n = new Text(c, SWT.BORDER);
      n.setText(name);
      n.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));
      new Label(c, SWT.NONE).setText("Zeitraum");
      Combo z = new Combo(c, SWT.READ_ONLY);
      for (Zeitraum x : Zeitraum.values())
        z.add(x.text);
      z.select(zeitraum.ordinal());
      new Label(c, SWT.NONE);
      Button alle = new Button(c, SWT.CHECK);
      alle.setText("Alle Konten");
      alle.setSelection(konten.isEmpty());
      Label l = new Label(c, SWT.NONE);
      l.setText("Konten");
      l.setLayoutData(new GridData(GridData.VERTICAL_ALIGN_BEGINNING));
      Table t = new Table(c, SWT.CHECK | SWT.BORDER | SWT.V_SCROLL);
      t.setLayoutData(new GridData(GridData.FILL_BOTH));
      t.setEnabled(!konten.isEmpty());
      for (List<Konto> block : Startseite.bloecke().values())
        for (Konto k : block)
        {
          TableItem i = new TableItem(t, SWT.NONE);
          i.setText(Startseite.name(k));
          i.setData(k.getID());
          i.setChecked(konten.isEmpty() || konten.contains(k.getID()));
        }
      alle.addListener(SWT.Selection, e -> t.setEnabled(!alle.getSelection()));
      ButtonArea b = new ButtonArea();
      b.addButton("Übernehmen", x -> {
        List<String> ids = new ArrayList<>();
        for (TableItem i : t.getItems())
          if (i.getChecked())
            ids.add((String) i.getData());
        if (ids.isEmpty() && !alle.getSelection())
          throw new ApplicationException("Bitte mindestens ein Konto ankreuzen.");
        name = n.getText().isBlank() ? "Kontosaldenverlauf" : n.getText().trim();
        zeitraum = Zeitraum.values()[z.getSelectionIndex()];
        konten = alle.getSelection() ? new ArrayList<>() : ids;
        close();
      }, null, true, "ok.png");
      b.addButton("Abbrechen", x -> {
        throw new OperationCanceledException();
      }, null, false, "process-stop.png");
      b.paint(parent);
    }
  }
}
