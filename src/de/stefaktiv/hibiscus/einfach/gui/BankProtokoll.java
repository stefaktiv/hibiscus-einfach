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

import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Sash;

import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.logging.Logger;

/**
 * Unterdrueckt in der einfachen Ansicht das Jameica-Statusfenster, das sich bei
 * jedem Bankvorgang unten mit dem kompletten Protokoll oeffnet.
 *
 * Das Fenster wird nur versteckt (nicht geschlossen), damit Jameica/Hibiscus
 * weiter hineinschreiben koennen. Den Text lesen wir mit und stellen
 * <ul>
 *   <li>die jeweils letzte Meldung als einzelne Statuszeile und</li>
 *   <li>das komplette Protokoll fuer den "Details"-Knopf</li>
 * </ul>
 * bereit.
 */
public class BankProtokoll
{
  private final static String KEY = "hibiscus.einfach.beobachtet";

  private static boolean installiert = false;
  private static String protokoll    = "";
  private static String letzteZeile  = null;
  private static Consumer<String> beobachter = null;

  /** Beim Sammelabruf: Protokoll ueber mehrere Vorgaenge hinweg behalten. */
  private static boolean sammeln     = false;
  /** Bereits gesammeltes Protokoll vorheriger Vorgaenge. */
  private static String basis        = "";

  /**
   * Haengt sich einmalig an das Statusfenster von Jameica.
   */
  public static void installieren()
  {
    if (installiert)
      return;

    try
    {
      final Composite snapin = GUI.getView().getSnapin();
      if (snapin == null || snapin.isDisposed())
        return;

      Listener l = e -> pruefen(snapin);
      snapin.addListener(SWT.Show,l);
      snapin.addListener(SWT.Resize,l);
      installiert = true;
    }
    catch (Exception e)
    {
      Logger.error("unable to install snapin listener",e);
    }
  }

  /**
   * Legt fest, wer ueber neue Statuszeilen informiert wird.
   * @param b Empfaenger oder NULL zum Abmelden.
   */
  public static void setBeobachter(Consumer<String> b)
  {
    beobachter = b;
  }

  /**
   * Beim Abruf aller Konten startet Hibiscus pro Zugangsverfahren einen eigenen
   * Vorgang. Damit das Protokoll trotzdem vollstaendig bleibt, wird es in diesem
   * Modus nicht bei jedem neuen Vorgang geleert, sondern fortgesetzt.
   * @param b true, um ab jetzt zu sammeln (leert das bisherige Protokoll); false zum Beenden.
   */
  public static void setSammeln(boolean b)
  {
    sammeln = b;
    if (b)
    {
      basis = "";
      if (sammeln)
      {
        // Vorgang gehoert zum laufenden Sammelabruf: bisheriges Protokoll behalten
        basis = protokoll.length() > 0 ? protokoll + (protokoll.endsWith("\n") ? "" : "\n") + "\n" : "";
      }
      else
      {
        basis = "";
        protokoll = "";
        letzteZeile = null;
      }
    }
  }

  /**
   * @return das komplette Protokoll des letzten Bankvorgangs.
   */
  public static String getProtokoll()
  {
    return protokoll;
  }

  /**
   * @return die zuletzt gemeldete Statuszeile oder NULL.
   */
  public static String getLetzteZeile()
  {
    return letzteZeile;
  }

  /**
   * Prueft, ob gerade eine der einfachen Seiten angezeigt wird.
   */
  private static boolean einfacheAnsichtAktiv()
  {
    AbstractView v = GUI.getCurrentView();
    return (v instanceof HauptView) || (v instanceof UeberweisungView);
  }

  /**
   * Wird aufgerufen, wenn das Statusfenster eingeblendet oder in der Groesse veraendert wird.
   */
  private static void pruefen(final Composite snapin)
  {
    if (snapin.isDisposed() || !einfacheAnsichtAktiv())
      return;

    // 1. Protokoll-Textfeld finden und mitlesen
    beobachten(snapin);

    // 2. Statusfenster wieder verstecken
    if (!(snapin.getParent() instanceof SashForm))
      return;

    final SashForm sash = (SashForm) snapin.getParent();
    if (sash.getMaximizedControl() != null)
      return; // ist bereits versteckt

    GUI.getDisplay().asyncExec(() -> {
      if (sash.isDisposed() || sash.getMaximizedControl() != null || !einfacheAnsichtAktiv())
        return;
      for (Control c : sash.getChildren())
      {
        if (c != snapin && !(c instanceof Sash))
        {
          sash.setMaximizedControl(c);
          return;
        }
      }
    });
  }

  /**
   * Sucht rekursiv das Protokoll-Textfeld und meldet sich dort als Zuhoerer an.
   */
  private static void beobachten(Control c)
  {
    if (c instanceof StyledText)
    {
      final StyledText st = (StyledText) c;
      if (st.getData(KEY) != null)
        return;

      // Neues Textfeld = neuer Bankvorgang
      st.setData(KEY,Boolean.TRUE);
      if (sammeln)
      {
        // Vorgang gehoert zum laufenden Sammelabruf: bisheriges Protokoll behalten
        basis = protokoll.length() > 0 ? protokoll + (protokoll.endsWith("\n") ? "" : "\n") + "\n" : "";
      }
      else
      {
        basis = "";
        protokoll = "";
        letzteZeile = null;
      }
      uebernehmen(st);
      st.addListener(SWT.Modify,e -> uebernehmen(st));
      return;
    }

    if (c instanceof Composite)
    {
      for (Control child : ((Composite) c).getChildren())
        beobachten(child);
    }
  }

  /**
   * Uebernimmt den aktuellen Text und ermittelt die letzte sinnvolle Zeile.
   */
  private static void uebernehmen(StyledText st)
  {
    if (st.isDisposed())
      return;

    protokoll = basis + st.getText();

    // Die letzte Zeile nur aus dem aktuellen Vorgang ermitteln
    String[] zeilen = st.getText().split("\\r?\\n");
    for (int i=zeilen.length-1;i>=0;--i)
    {
      String z = zeilen[i].trim();
      // Zeitstempel "[31.10.2026 14:55:01] " entfernen
      z = z.replaceFirst("^\\[[^\\]]*\\]\\s*","").trim();
      // Leerzeilen und Trennlinien "*****" ueberspringen
      if (z.length() == 0 || z.matches("^[*\\-=]+$"))
        continue;

      if (!z.equals(letzteZeile))
      {
        letzteZeile = z;
        if (beobachter != null)
          beobachter.accept(z);
      }
      return;
    }
  }
}
