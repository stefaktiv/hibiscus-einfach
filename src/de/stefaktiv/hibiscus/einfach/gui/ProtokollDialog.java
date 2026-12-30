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
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.dialogs.AbstractDialog;
import de.willuhn.logging.Logger;

/**
 * Zeigt das komplette Protokoll des letzten Bankvorgangs in einem Popup an.
 * Gedacht vor allem fuer den Helfer (z.B. bei Fehlern).
 */
public class ProtokollDialog extends AbstractDialog<Object>
{
  /**
   * ct.
   */
  public ProtokollDialog()
  {
    super(POSITION_CENTER,true);
    setTitle("Einzelheiten zum letzten Bankvorgang");
    setSize(Stil.getGroesse() * 55,Stil.getGroesse() * 35);
  }

  /**
   * Oeffnet den Dialog.
   */
  public static void zeigen()
  {
    try
    {
      new ProtokollDialog().open();
    }
    catch (Exception e)
    {
      Logger.debug("dialog closed: " + e.getMessage());
    }
  }

  @Override
  protected void paint(Composite parent) throws Exception
  {
    Composite c = new Composite(parent,SWT.NONE);
    GridLayout gl = new GridLayout(2,false);
    gl.marginWidth = 15;
    gl.marginHeight = 15;
    gl.verticalSpacing = 15;
    c.setLayout(gl);
    c.setLayoutData(new GridData(GridData.FILL_BOTH));

    Label u = Stil.label(c,"Einzelheiten zum letzten Bankvorgang",Stil.gross());
    GridData gdU = new GridData(GridData.FILL_HORIZONTAL);
    gdU.horizontalSpan = 2;
    u.setLayoutData(gdU);

    String p = BankProtokoll.getProtokoll();
    final Text text = new Text(c,SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL | SWT.BORDER);
    text.setFont(Stil.normal());
    text.setText(p != null && p.trim().length() > 0 ? p : "Es liegen noch keine Einzelheiten vor.");
    GridData gdT = new GridData(GridData.FILL_BOTH);
    gdT.horizontalSpan = 2;
    text.setLayoutData(gdT);
    // ans Ende scrollen, sobald das Fenster aufgebaut ist - dort steht das Wichtigste
    GUI.getDisplay().asyncExec(() -> {
      if (!text.isDisposed())
      {
        text.setSelection(text.getCharCount());
        text.showSelection();
      }
    });

    Button kopieren = Stil.kleinerKnopf(c,"Text kopieren");
    kopieren.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_BEGINNING | GridData.VERTICAL_ALIGN_END));
    kopieren.addListener(SWT.Selection,e -> {
      Clipboard cb = new Clipboard(GUI.getDisplay());
      try
      {
        cb.setContents(new Object[]{text.getText()},new Transfer[]{TextTransfer.getInstance()});
      }
      finally
      {
        cb.dispose();
      }
    });

    Button schliessen = Stil.knopf(c,"Schließen");
    GridData gdS = new GridData(GridData.HORIZONTAL_ALIGN_END);
    gdS.widthHint = Stil.getGroesse() * 14;
    gdS.heightHint = Stil.getGroesse() * 4;
    schliessen.setLayoutData(gdS);
    schliessen.addListener(SWT.Selection,e -> close());
    getShell().setDefaultButton(schliessen);
  }

  @Override
  protected Object getData() throws Exception
  {
    return null;
  }
}
