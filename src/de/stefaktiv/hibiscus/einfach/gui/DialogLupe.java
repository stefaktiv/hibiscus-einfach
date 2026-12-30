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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;

import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.hbci.HBCI;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.I18N;

/**
 * Vergroessert die Fenster von Hibiscus fuer PIN- und TAN-Eingabe (inkl.
 * QR-/Matrix-Code, Auftragsfreigabe, Auswahl des TAN-Verfahrens/-Mediums),
 * sobald sie sich oeffnen - aber nur, solange die einfache Ansicht aktiv ist.
 *
 * Die Fenster selbst gehoeren zu Hibiscus und werden nicht veraendert. Das Plugin
 * erkennt sie beim Oeffnen am Fenstertitel und
 * <ul>
 *   <li>vergroessert alle Schriften (Texte, Eingabefelder, Knoepfe) passend zur
 *       eingestellten Schriftgroesse der einfachen Ansicht,</li>
 *   <li>vergroessert einen kleinen QR-/Matrix-Code (scharf, ohne Weichzeichnen) und</li>
 *   <li>passt die Fenstergroesse an und zentriert das Fenster.</li>
 * </ul>
 * Abschaltbar mit {@code dialoge.vergroessern=false}.
 */
public class DialogLupe
{
  private final static String KEY = "hibiscus.einfach.lupe";

  private static boolean installiert = false;
  private static Set<String> titel = null;
  private final static Map<String,Font> fonts = new HashMap<String,Font>();

  /**
   * Haengt sich einmalig an die Anzeige an.
   */
  public static synchronized void installieren()
  {
    if (installiert)
      return;
    installiert = true;
    GUI.getDisplay().addFilter(SWT.Activate,e -> {
      try
      {
        if (!(e.widget instanceof Shell))
          return;
        Shell s = (Shell) e.widget;
        if (s.isDisposed() || s.getData(KEY) != null)
          return;
        if (!Modus.isEinfach() || !Stil.SETTINGS.getBoolean("dialoge.vergroessern",true))
          return;
        if (!istBankDialog(s.getText()))
          return;
        s.setData(KEY,Boolean.TRUE);
        vergroessern(s);
      }
      catch (Throwable t)
      {
        // Darf die Bankkommunikation niemals stoeren
        Logger.warn("unable to enlarge dialog: " + t);
      }
    });
  }

  /**
   * Prueft anhand des Fenstertitels, ob es ein PIN-/TAN-Fenster von Hibiscus ist.
   * Die Titel werden ueber die Uebersetzungen von Hibiscus ermittelt (funktioniert
   * also auch, wenn Jameica in einer anderen Sprache laeuft).
   */
  static boolean istBankDialog(String text)
  {
    if (text == null || text.length() == 0)
      return false;
    for (String t : titel())
    {
      if (text.startsWith(t))
        return true;
    }
    return false;
  }

  private static synchronized Set<String> titel()
  {
    if (titel != null)
      return titel;
    Set<String> l = new LinkedHashSet<String>();
    String[] deutsch = {"PIN-Eingabe","TAN-Eingabe","Auftrag freigeben","Auswahl des PIN/TAN-Verfahrens",
                        // Namensabgleich des Empfaengers (Verification of Payee, seit Hibiscus 2.12.2)
                        // und das Folgefenster zum Uebernehmen des korrigierten Namens ins Adressbuch
                        "Namensabgleich des Empfängers","Namensabgleich der Empfänger","Änderungen speichern",
                        "PIN/TAN-Verfahren - Konto","Auswahl des TAN-Mediums","TAN-Medium - Konto"};
    for (String s : deutsch)
      l.add(s);
    try
    {
      I18N i18n = Application.getPluginLoader().getPlugin(HBCI.class).getResources().getI18N();
      for (String s : new String[]{"PIN-Eingabe","TAN-Eingabe","Auftrag freigeben","Auswahl des PIN/TAN-Verfahrens","Auswahl des TAN-Mediums",
                                   "Namensabgleich des Empfängers","Namensabgleich der Empfänger","Änderungen speichern"})
        l.add(i18n.tr(s));
      // Titel mit Platzhalter: nur den festen Anfang verwenden
      for (String s : new String[]{"TAN-Eingabe - Konto {0}","Auftrag freigeben - Konto {0}","PIN/TAN-Verfahren - Konto {0}","TAN-Medium - Konto {0}","PIN-Eingabe. Konto: {0}"})
      {
        String t = i18n.tr(s,"");
        if (t != null && t.trim().length() > 3)
          l.add(t.trim());
      }
    }
    catch (Throwable t)
    {
      Logger.warn("unable to load hibiscus dialog titles: " + t);
    }
    titel = l;
    return titel;
  }

  /**
   * Vergroessert das Fenster.
   */
  static void vergroessern(Shell s)
  {
    int ziel = Stil.getGroesse();
    int system = GUI.getDisplay().getSystemFont().getFontData()[0].getHeight();
    if (system <= 0)
      system = 9;
    double faktor = Math.max(1.0,Math.min(2.5,(double) ziel / system));
    if (faktor <= 1.05)
      return; // nichts zu tun

    java.util.List<Control> alle = new ArrayList<Control>();
    sammeln(s,alle);

    // 1. Schriften
    for (Control c : alle)
    {
      Font f = c.getFont();
      if (f == null || f.isDisposed())
        continue;
      FontData fd = f.getFontData()[0];
      int neu = (int) Math.round(fd.getHeight() * faktor);
      c.setFont(font(fd.getName(),neu,fd.getStyle()));
    }

    // 1b. Tabellen: Zeilenschrift (Jameica setzt sie teils je Zeile) und Spaltenbreiten an die
    // groessere Schrift anpassen. Jameica stellt gespeicherte Spaltenbreiten erst nach dem Oeffnen
    // ein - daher jetzt und nochmals kurz danach.
    final double f = faktor;
    for (Control c : alle)
    {
      if (!(c instanceof org.eclipse.swt.widgets.Table))
        continue;
      final org.eclipse.swt.widgets.Table t = (org.eclipse.swt.widgets.Table) c;
      tabelleAnpassen(t,f);
      // Bei jeder Groessenaenderung der Tabelle neu einpassen - die endgueltige Breite steht erst
      // fest, wenn das Fenster vergroessert und neu aufgebaut ist
      t.addListener(SWT.Resize,e -> GUI.getDisplay().asyncExec(() -> tabelleAnpassen(t,f)));
      GUI.getDisplay().timerExec(400,() -> tabelleAnpassen(t,f));
    }

    // 2. QR-/Matrix-Code: kleine Codes scharf vergroessern
    int zielBild = ziel * 18; // bei 16 pt ca. 290 Pixel
    for (Control c : alle)
    {
      if (!(c instanceof Label))
        continue;
      final Label l = (Label) c;
      Image img = l.getImage();
      if (img == null || img.isDisposed())
        continue;
      Rectangle r = img.getBounds();
      if (r.width < 80 || r.width >= zielBild)
        continue; // Symbole (klein) und bereits grosse Codes nicht anfassen
      int neu = (zielBild / r.width) * r.width; // ganzzahliges Vielfaches -> bleibt scharf
      if (neu <= r.width)
        continue;
      Image gross = new Image(GUI.getDisplay(),neu,neu * r.height / r.width);
      GC gc = new GC(gross);
      try
      {
        gc.setAntialias(SWT.OFF);
        gc.setInterpolation(SWT.NONE);
        gc.drawImage(img,0,0,r.width,r.height,0,0,neu,neu * r.height / r.width);
      }
      finally
      {
        gc.dispose();
      }
      l.setImage(gross);
      l.addListener(SWT.Dispose,e -> {
        if (!gross.isDisposed())
          gross.dispose();
      });
      Object ld = l.getLayoutData();
      if (ld instanceof org.eclipse.swt.layout.GridData)
      {
        ((org.eclipse.swt.layout.GridData) ld).widthHint = SWT.DEFAULT;
        ((org.eclipse.swt.layout.GridData) ld).heightHint = SWT.DEFAULT;
      }
    }

    // 3. Fenstergroesse anpassen und zentrieren.
    // Die Groesse wird aus dem Inhalt berechnet - NICHT aus der aktuellen Fenstergroesse:
    // Hibiscus merkt sich bei manchen Fenstern (z.B. QR-Code) die zuletzt verwendete Groesse.
    // Wuerde man darauf jedes Mal einen Faktor rechnen, wuerde das Fenster bei jedem Oeffnen wachsen.
    s.layout(true,true);
    Rectangle m = s.getMonitor().getClientArea();
    int bevorzugt = s.computeSize(SWT.DEFAULT,SWT.DEFAULT).x;
    // Fenster mit Tabelle (z.B. Namensabgleich) duerfen breiter werden - bis fast zur Bildschirmbreite
    boolean tabelle = false;
    for (Control c : alle)
      tabelle |= (c instanceof org.eclipse.swt.widgets.Table);
    int maxBreite = tabelle ? (int) (m.width * 0.95) : ziel * 70;
    int w = Math.min(m.width,Math.max(ziel * 40,Math.min(bevorzugt,maxBreite)));
    // Etwas Zusatzhoehe, damit mehrzeilige Bereiche (z.B. "Informationen der Bank") nicht
    // auf eine Zeile zusammenschrumpfen, wenn der QR-Code groesser wird
    int h = Math.min(m.height,s.computeSize(w,SWT.DEFAULT).y + ziel * 5);
    s.setSize(w,h);
    s.setLocation(m.x + (m.width - w) / 2,m.y + Math.max(0,(m.height - h) / 2));
    s.layout(true,true);
    Logger.info("enlarged dialog \"" + s.getText() + "\" to " + w + "x" + h);
  }

  private static void sammeln(Control c, java.util.List<Control> l)
  {
    l.add(c);
    if (c instanceof Composite)
    {
      for (Control x : ((Composite) c).getChildren())
        sammeln(x,l);
    }
  }

  private static Font font(String name, int size, int style)
  {
    String key = name + "/" + size + "/" + style;
    Font f = fonts.get(key);
    if (f == null || f.isDisposed())
    {
      f = new Font(GUI.getDisplay(),name,size,style);
      fonts.put(key,f);
    }
    return f;
  }

  /**
   * Vergroessert die Schrift einzelner Tabellenzeilen und verbreitert die Spalten passend
   * (nur verbreitern, nie verkleinern). Mehrfach aufrufbar.
   */
  /** Merker an der Tabelle: die natuerlichen Spaltenbreiten. */
  private final static String KEY_SPALTEN = "hibiscus.einfach.lupe.spalten";

  private static void tabelleAnpassen(org.eclipse.swt.widgets.Table t, double faktor)
  {
    if (t == null || t.isDisposed())
      return;
    try
    {
      for (org.eclipse.swt.widgets.TableItem it : t.getItems())
      {
        if (it.getData(KEY) != null)
          continue;
        it.setData(KEY,Boolean.TRUE);
        Font f = it.getFont();
        if (f != null && !f.isDisposed() && f != t.getFont())
        {
          FontData fd = f.getFontData()[0];
          it.setFont(font(fd.getName(),(int) Math.round(fd.getHeight() * faktor),fd.getStyle()));
        }
      }
      // Natuerliche Spaltenbreiten (passend zum Inhalt in grosser Schrift) einmal ermitteln und
      // merken. Spaeter nur noch setWidth() - unter Linux/GTK wird ein wiederholtes pack()
      // gefolgt von setWidth() sonst nicht immer neu gezeichnet.
      org.eclipse.swt.widgets.TableColumn[] cols = t.getColumns();
      if (t.getData(KEY_SPALTEN) == null)
      {
        if (t.getItemCount() == 0)
          return; // noch kein Inhalt - spaeter erneut
        int[] natuerlich = new int[cols.length];
        for (int i=0;i<cols.length;++i)
        {
          if (cols[i].getWidth() <= 0)
            continue; // ausgeblendete Spalten nicht anfassen
          cols[i].pack();
          natuerlich[i] = cols[i].getWidth();
        }
        t.setData(KEY_SPALTEN,natuerlich);
      }
      int[] natuerlich = (int[]) t.getData(KEY_SPALTEN);
      int summe = 0;
      for (int n : natuerlich)
        summe += n;

      // Passt die Tabelle nicht in den vorhandenen Platz, alle Spalten gleichmaessig schmaler machen,
      // damit jede Spalte sichtbar bleibt (statt rechts abgeschnitten zu werden)
      int platz = t.getClientArea().width;
      double faktorBreite = (platz > 50 && summe > platz) ? (double) (platz - 2) / summe : 1.0d;
      for (int i=0;i<cols.length && i<natuerlich.length;++i)
      {
        if (natuerlich[i] <= 0)
          continue;
        int w = Math.max(20,(int) Math.floor(natuerlich[i] * faktorBreite));
        if (cols[i].getWidth() != w)
          cols[i].setWidth(w);
      }
    }
    catch (Throwable e)
    {
      Logger.warn("unable to adjust table: " + e);
    }
  }
}
