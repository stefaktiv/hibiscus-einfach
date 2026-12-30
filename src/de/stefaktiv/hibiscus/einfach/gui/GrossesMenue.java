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

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;

import de.willuhn.jameica.gui.GUI;

/**
 * Kontextmenue (rechte Maustaste) in grosser Schrift.
 *
 * Normale Menues sind Menues des Betriebssystems - deren Schrift laesst sich unter
 * Windows und Linux nicht aendern. Daher hier ein kleines, randloses Fenster, das wie
 * ein Menue aussieht und sich auch so verhaelt:
 * <ul>
 *   <li>Eintrag unter der Maus wird hervorgehoben, Klick fuehrt ihn aus</li>
 *   <li>Klick daneben, Wechsel in ein anderes Fenster oder ESC schliesst es</li>
 *   <li>Nicht verfuegbare Eintraege sind grau und reagieren nicht</li>
 * </ul>
 */
public class GrossesMenue
{
  private final Shell shell;
  private final Composite inhalt;
  private final Color hover;

  /**
   * ct.
   * @param owner das Element, zu dem das Menue gehoert.
   */
  public GrossesMenue(Control owner)
  {
    this.shell = new Shell(owner.getShell(),SWT.NO_TRIM | SWT.ON_TOP);

    // Duenner grauer Rahmen: Fenster grau, darin ein weisser Inhaltsbereich mit 1 Pixel Abstand
    GridLayout rahmen = new GridLayout(1,false);
    rahmen.marginWidth = 1;
    rahmen.marginHeight = 1;
    this.shell.setLayout(rahmen);
    this.shell.setBackground(Stil.grau());

    this.inhalt = new Composite(this.shell,SWT.NONE);
    this.inhalt.setLayoutData(new GridData(GridData.FILL_BOTH));
    GridLayout gl = new GridLayout(2,false);
    gl.marginWidth = 4;
    gl.marginHeight = 4;
    gl.horizontalSpacing = 0;
    gl.verticalSpacing = 0;
    this.inhalt.setLayout(gl);
    this.inhalt.setBackground(GUI.getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));

    this.hover = GUI.getDisplay().getSystemColor(SWT.COLOR_LIST_SELECTION);

    // Schliessen, sobald das Menue den Fokus verliert (Klick daneben, anderes Fenster)
    this.shell.addListener(SWT.Deactivate,e -> schliessen());
    // ESC schliesst
    this.shell.addListener(SWT.Traverse,e -> {
      if (e.detail == SWT.TRAVERSE_ESCAPE)
      {
        e.doit = false;
        schliessen();
      }
    });
  }

  /**
   * Fuegt einen Eintrag hinzu.
   * @param text Beschriftung.
   * @param kuerzel Tastenkuerzel (rechts, grau) oder NULL.
   * @param aktiv false fuer einen grauen, nicht anklickbaren Eintrag.
   * @param aktion was beim Anklicken passieren soll.
   */
  public void eintrag(String text, String kuerzel, boolean aktiv, Runnable aktion)
  {
    final Label l1 = zelle(text,aktiv ? null : Stil.grau());
    final Label l2 = zelle(kuerzel != null ? "   " + kuerzel : "",Stil.grau());
    ((GridData) l1.getLayoutData()).grabExcessHorizontalSpace = true;

    if (!aktiv)
      return;

    final Color normal = this.inhalt.getBackground();
    final Color normalText = l1.getForeground();
    final Color hoverText = GUI.getDisplay().getSystemColor(SWT.COLOR_LIST_SELECTION_TEXT);

    Listener enter = e -> {
      l1.setBackground(hover);
      l2.setBackground(hover);
      l1.setForeground(hoverText);
      l2.setForeground(hoverText);
    };
    Listener exit = e -> {
      if (l1.isDisposed())
        return;
      l1.setBackground(normal);
      l2.setBackground(normal);
      l1.setForeground(normalText);
      l2.setForeground(Stil.grau());
    };
    Listener klick = e -> {
      if (e.button != 1 && e.button != 3)
        return;
      schliessen();
      // Erst nach dem Schliessen ausfuehren, damit z.B. Dialoge nicht hinter dem Menue landen
      GUI.getDisplay().asyncExec(aktion);
    };
    for (Label l : new Label[]{l1,l2})
    {
      l.addListener(SWT.MouseEnter,enter);
      l.addListener(SWT.MouseExit,exit);
      l.addListener(SWT.MouseUp,klick);
    }
  }

  /**
   * Fuegt eine Trennlinie hinzu.
   */
  public void trenner()
  {
    Label sep = new Label(this.inhalt,SWT.SEPARATOR | SWT.HORIZONTAL);
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.horizontalSpan = 2;
    gd.verticalIndent = 3;
    sep.setLayoutData(gd);
    Label luft = new Label(this.inhalt,SWT.NONE);
    GridData gd2 = new GridData();
    gd2.horizontalSpan = 2;
    gd2.heightHint = 3;
    luft.setLayoutData(gd2);
    luft.setBackground(this.inhalt.getBackground());
  }

  private Label zelle(String text, Color farbe)
  {
    Label l = new Label(this.inhalt,SWT.NONE);
    l.setText(" " + text + " ");
    l.setFont(Stil.normal());
    l.setBackground(this.inhalt.getBackground());
    if (farbe != null)
      l.setForeground(farbe);
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.heightHint = Stil.getGroesse() * 2 + 4;
    l.setLayoutData(gd);
    return l;
  }

  /**
   * Zeigt das Menue an der angegebenen Bildschirmposition an
   * (so verschoben, dass es vollstaendig auf dem Bildschirm bleibt).
   * @param x X-Position (Bildschirmkoordinaten).
   * @param y Y-Position (Bildschirmkoordinaten).
   */
  public void zeigen(int x, int y)
  {
    this.shell.pack();
    Point size = this.shell.getSize();
    Rectangle bereich = this.shell.getMonitor().getClientArea();
    if (x + size.x > bereich.x + bereich.width)
      x = Math.max(bereich.x,bereich.x + bereich.width - size.x);
    if (y + size.y > bereich.y + bereich.height)
      y = Math.max(bereich.y,y - size.y);
    this.shell.setLocation(x,y);
    this.shell.open();
    this.shell.setFocus();
  }

  /**
   * Schliesst das Menue.
   */
  public void schliessen()
  {
    if (!this.shell.isDisposed())
      this.shell.dispose();
  }

  /**
   * @return true, wenn das Menue (noch) angezeigt wird.
   */
  public boolean offen()
  {
    return !this.shell.isDisposed() && this.shell.isVisible();
  }

  /**
   * @return die Eintraege (fuer Tests): Text und ob anklickbar.
   */
  public String beschreibung()
  {
    StringBuilder sb = new StringBuilder();
    if (this.inhalt.isDisposed())
      return "(geschlossen)";
    for (Control c : this.inhalt.getChildren())
    {
      if (c instanceof Label && (c.getStyle() & SWT.SEPARATOR) == 0 && ((Label) c).getText().trim().length() > 0)
        sb.append("[").append(((Label) c).getText().trim()).append("] ");
    }
    return sb.toString();
  }

  /**
   * @return das Fenster des Menues.
   */
  Composite getShell()
  {
    return this.shell;
  }
}
