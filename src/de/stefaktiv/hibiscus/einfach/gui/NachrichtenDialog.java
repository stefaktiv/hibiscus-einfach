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
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import de.willuhn.datasource.rmi.DBIterator;
import de.willuhn.jameica.gui.dialogs.AbstractDialog;
import de.willuhn.jameica.hbci.HBCI;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.rmi.Nachricht;
import de.willuhn.logging.Logger;

/**
 * Zeigt die "System-Nachrichten der Bank" (Institutsnachrichten) gross an.
 * Das sind freie Textmitteilungen, die die Bank beim Abruf mitschickt (z.B.
 * Wartungsarbeiten, Sicherheitshinweise) - keine Kontoauszuege.
 * Ungelesene Nachrichten stehen oben und sind fett; beim Oeffnen werden sie
 * als gelesen markiert (wie in Hibiscus selbst).
 */
public class NachrichtenDialog extends AbstractDialog<Object>
{
  /**
   * ct.
   */
  public NachrichtenDialog()
  {
    super(POSITION_CENTER,true);
    setTitle("Nachrichten der Bank");
    setSize(Stil.getGroesse() * 55,Stil.getGroesse() * 35);
  }

  /**
   * Oeffnet den Dialog.
   */
  public static void zeigen()
  {
    try
    {
      new NachrichtenDialog().open();
    }
    catch (Exception e)
    {
      Logger.debug("dialog closed: " + e.getMessage());
    }
  }

  /**
   * @return Anzahl ungelesener Nachrichten der Bank.
   */
  public static int anzahlUngelesen()
  {
    try
    {
      DBIterator list = Settings.getDBService().createList(Nachricht.class);
      list.addFilter("gelesen is null or gelesen = 0");
      return list.size();
    }
    catch (Throwable t)
    {
      Logger.warn("unable to count bank messages: " + t);
      return 0;
    }
  }

  @Override
  protected void paint(Composite parent) throws Exception
  {
    Composite c = new Composite(parent,SWT.NONE);
    GridLayout gl = new GridLayout(1,false);
    gl.marginWidth = 15;
    gl.marginHeight = 15;
    gl.verticalSpacing = 15;
    c.setLayout(gl);
    c.setLayoutData(new GridData(GridData.FILL_BOTH));

    Label u = Stil.label(c,"Nachrichten Ihrer Bank",Stil.gross());
    u.setLayoutData(new GridData(GridData.FILL_HORIZONTAL));

    // Nachrichten laden: ungelesene zuerst, jeweils neueste oben
    List<Nachricht> neu = new ArrayList<Nachricht>();
    List<Nachricht> alt = new ArrayList<Nachricht>();
    DBIterator list = Settings.getDBService().createList(Nachricht.class);
    list.setOrder("ORDER BY datum DESC");
    while (list.hasNext())
    {
      Nachricht n = (Nachricht) list.next();
      (n.isGelesen() ? alt : neu).add(n);
    }

    StyledText text = new StyledText(c,SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.WRAP | SWT.BORDER);
    text.setFont(Stil.normal());
    text.setLayoutData(new GridData(GridData.FILL_BOTH));
    text.setLeftMargin(8);
    text.setRightMargin(8);
    text.setTopMargin(6);

    if (neu.isEmpty() && alt.isEmpty())
    {
      text.setText("Es liegen keine Nachrichten Ihrer Bank vor.");
    }
    else
    {
      StringBuilder sb = new StringBuilder();
      List<int[]> fett = new ArrayList<int[]>();
      List<Nachricht> alle = new ArrayList<Nachricht>(neu);
      alle.addAll(alt);
      for (Nachricht n : alle)
      {
        String bank = IbanHilfe.bankName(n.getBLZ());
        // Hibiscus speichert bei Bank-Nachrichten nur das Datum (ohne Uhrzeit)
        String kopf = (n.getDatum() != null ? HBCI.DATEFORMAT.format(n.getDatum()) : "")
                    + (bank != null ? "  –  " + bank : "")
                    + (n.isGelesen() ? "" : "  –  NEU");
        fett.add(new int[]{sb.length(),kopf.length()});
        sb.append(kopf).append("\n");
        sb.append(HauptView.nichtNull(n.getNachricht())).append("\n\n");
      }
      text.setText(sb.toString());
      for (int[] f : fett)
      {
        StyleRange r = new StyleRange();
        r.start = f[0];
        r.length = f[1];
        r.font = Stil.fett();
        text.setStyleRange(r);
      }

      // Beim Ansehen als gelesen markieren
      for (Nachricht n : neu)
      {
        try
        {
          n.setGelesen(true);
          n.store();
        }
        catch (Exception e)
        {
          Logger.warn("unable to mark bank message read: " + e);
        }
      }
    }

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
