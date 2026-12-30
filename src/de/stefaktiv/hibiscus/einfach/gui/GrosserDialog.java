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
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.dialogs.AbstractDialog;
import de.willuhn.logging.Logger;

/**
 * Einfacher Dialog mit grosser Schrift und grossen Knoepfen.
 * Kann als reine Mitteilung (ein Knopf "OK") oder als Ja/Nein-Frage verwendet werden.
 */
public class GrosserDialog extends AbstractDialog<Boolean>
{
  private String ueberschrift = null;
  private String text         = null;
  private String ja           = null;
  private String nein         = null;
  private boolean ergebnis    = false;

  /**
   * ct.
   * @param titel Fenstertitel und Ueberschrift.
   * @param text der eigentliche Text.
   * @param ja Beschriftung des Bestaetigen-Knopfes.
   * @param nein Beschriftung des Abbrechen-Knopfes oder NULL fuer eine reine Mitteilung.
   */
  public GrosserDialog(String titel, String text, String ja, String nein)
  {
    super(POSITION_CENTER);
    this.ueberschrift = titel;
    this.text = text;
    this.ja = ja;
    this.nein = nein;
    this.setTitle(titel);
    this.setSize(Stil.getGroesse() * 50,SWT.DEFAULT);
  }

  /**
   * Zeigt eine Mitteilung mit einem OK-Knopf.
   * @param titel Ueberschrift.
   * @param text Text.
   */
  public static void mitteilung(String titel, String text)
  {
    try
    {
      new GrosserDialog(titel,text,"OK",null).open();
    }
    catch (Exception e)
    {
      Logger.debug("dialog closed: " + e.getMessage());
    }
  }

  /**
   * Stellt eine Ja/Nein-Frage.
   * @param titel Ueberschrift.
   * @param text Frage.
   * @param ja Text des Ja-Knopfes.
   * @param nein Text des Nein-Knopfes.
   * @return true, wenn mit "Ja" beantwortet.
   */
  public static boolean frage(String titel, String text, String ja, String nein)
  {
    try
    {
      Boolean b = new GrosserDialog(titel,text,ja,nein).open();
      return b != null && b.booleanValue();
    }
    catch (Exception e)
    {
      // Fenster ueber das X geschlossen
      return false;
    }
  }

  @Override
  protected void paint(Composite parent) throws Exception
  {
    Composite c = new Composite(parent,SWT.NONE);
    GridLayout gl = new GridLayout(1,false);
    gl.marginWidth  = 20;
    gl.marginHeight = 20;
    gl.verticalSpacing = 20;
    c.setLayout(gl);
    c.setLayoutData(new GridData(GridData.FILL_BOTH));

    Label u = Stil.label(c,this.ueberschrift,Stil.gross());
    u.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    Label t = Stil.label(c,this.text,Stil.normal());
    GridData gd = new GridData(GridData.FILL_BOTH);
    gd.widthHint = Stil.getGroesse() * 45;
    t.setLayoutData(gd);

    Composite buttons = new Composite(c,SWT.NONE);
    buttons.setLayout(new GridLayout(this.nein != null ? 2 : 1,true));
    buttons.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    if (this.nein != null)
    {
      Button n = Stil.knopf(buttons,this.nein);
      n.addSelectionListener(new SelectionAdapter() {
        @Override
        public void widgetSelected(SelectionEvent e)
        {
          ergebnis = false;
          close();
        }
      });
    }

    Button j = Stil.knopf(buttons,this.ja);
    j.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e)
      {
        ergebnis = true;
        close();
      }
    });

    // Bei Fragen ist "Nein" der sichere Standard, bei Mitteilungen "OK"
    if (this.nein == null)
      getShell().setDefaultButton(j);
  }

  @Override
  protected Boolean getData() throws Exception
  {
    return Boolean.valueOf(this.ergebnis);
  }
}
