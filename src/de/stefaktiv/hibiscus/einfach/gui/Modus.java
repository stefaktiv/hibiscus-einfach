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

import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.system.Customizing;
import de.willuhn.logging.Logger;

/**
 * Schaltet zwischen der einfachen Ansicht (ohne Navigationsbaum)
 * und der normalen Hibiscus-Oberflaeche um.
 */
public class Modus
{
  private final static String KEY_NAVI = "application.hidenavigation";

  /** true, solange die einfache Ansicht aktiv ist (nicht die Helfer-Ansicht). */
  private static boolean einfach = false;

  /**
   * @return true, solange die einfache Ansicht aktiv ist.
   */
  public static boolean isEinfach()
  {
    return einfach;
  }

  /**
   * Blendet die Navigation aus und zeigt die einfache Ansicht.
   */
  public static void einfach()
  {
    // Erst die Ansicht oeffnen - das ist das Wichtigste. Klappt das nicht,
    // darf die Navigation keinesfalls ausgeblendet sein, sonst kommt man nicht weiter.
    try
    {
      GUI.startView(HauptView.class,null);
    }
    catch (Throwable t)
    {
      Logger.error("unable to open simple view",t);
      sicher(() -> navigation(true));
      return;
    }

    // Danach die Oberflaeche aufraeumen. Jeder Schritt einzeln abgesichert:
    // Fehlt eine Funktion in der installierten Jameica-Version, wird sie einfach uebersprungen.
    einfach = true;
    sicher(() -> navigation(false));
    sicher(() -> leisten(false));
    sicher(() -> fenster(true));
    sicher(() -> DialogLupe.installieren());
  }

  /**
   * Blendet die Navigation wieder ein und zeigt die normale Hibiscus-Oberflaeche.
   */
  public static void experte()
  {
    einfach = false;
    sicher(() -> navigation(true));
    sicher(() -> leisten(true));
    sicher(() -> fenster(false));

    // Ein in der einfachen Ansicht verstecktes Statusfenster sauber schliessen
    sicher(() -> {
      if (GUI.getView().snappedIn())
        GUI.getView().snapOut();
    });

    GUI.startView(de.willuhn.jameica.hbci.gui.views.KontoList.class,null);
  }

  /**
   * Fuehrt einen Schritt aus und faengt dabei ALLE Fehler ab (auch NoSuchMethodError usw.,
   * die bei abweichenden Jameica-Versionen auftreten koennen).
   * @param r der Schritt.
   */
  private static void sicher(Runnable r)
  {
    try
    {
      r.run();
    }
    catch (Throwable t)
    {
      Logger.warn("skipping ui step: " + t);
    }
  }

  /**
   * Blendet die Statusleiste ganz unten (Datum/Uhrzeit mit Kalender, Meldungen) und
   * die Symbolleiste oben (Start, Kalender, ...) ein oder aus.
   * @param sichtbar true, wenn die Leisten angezeigt werden sollen.
   */
  private static void leisten(boolean sichtbar)
  {
    boolean geaendert = false;
    geaendert |= umschalten(GUI.getStatusBar(),"status",true,sichtbar);
    geaendert |= umschalten(iconBar(),"container",false,sichtbar);
    geaendert |= suche(sichtbar);
    if (geaendert)
      GUI.getShell().layout(true,true);
  }

  /**
   * Liefert die Symbolleiste von Jameica - falls es sie in der installierten Version gibt.
   * Die Symbolleiste existiert erst in neueren Jameica-Versionen (nach 2.12). Daher
   * per Reflection, damit das Plugin auch mit aelteren Versionen laeuft.
   * @return die Symbolleiste oder NULL.
   */
  private static Object iconBar()
  {
    try
    {
      return GUI.class.getMethod("getIconBar").invoke(null);
    }
    catch (Throwable t)
    {
      return null;
    }
  }

  /**
   * Blendet ein Bedienelement von Jameica ein oder aus.
   * Jameica bietet dafuer keine Funktion, daher ermitteln wir das Composite per Reflection.
   * @param part das Jameica-Element (StatusBar, IconBar).
   * @param feld Name des privaten Feldes mit dem Composite.
   * @param eltern true, wenn stattdessen das Eltern-Composite umgeschaltet werden soll.
   * @param sichtbar true, wenn das Element angezeigt werden soll.
   * @return true, wenn etwas geaendert wurde.
   */
  private static boolean umschalten(Object part, String feld, boolean eltern, boolean sichtbar)
  {
    if (part == null)
      return false;
    try
    {
      java.lang.reflect.Field f = part.getClass().getDeclaredField(feld);
      f.setAccessible(true);
      org.eclipse.swt.widgets.Composite c = (org.eclipse.swt.widgets.Composite) f.get(part);
      if (c == null || c.isDisposed())
        return false;
      if (eltern)
        c = c.getParent();
      if (c == null || c.isDisposed() || c == GUI.getShell() || c.getVisible() == sichtbar)
        return false;

      c.setVisible(sichtbar);
      Object ld = c.getLayoutData();
      if (ld instanceof org.eclipse.swt.layout.GridData)
        ((org.eclipse.swt.layout.GridData) ld).exclude = !sichtbar;
      return true;
    }
    catch (Throwable e)
    {
      // Nicht schlimm - dann bleibt das Element eben sichtbar
      Logger.warn("unable to toggle " + part.getClass().getSimpleName() + ": " + e.getMessage());
      return false;
    }
  }

  /**
   * Blendet die Navigation ein oder aus.
   * @param sichtbar true, wenn die Navigation angezeigt werden soll.
   */
  private static void navigation(boolean sichtbar)
  {
    boolean hidden = Customizing.SETTINGS.getBoolean(KEY_NAVI,false);
    if (hidden == !sichtbar)
      return; // ist schon so

    Customizing.SETTINGS.setAttribute(KEY_NAVI,!sichtbar);
    GUI.toggleNavigation();
  }

  /**
   * Setzt den Fenstermodus.
   * Einfache Ansicht: je nach Einstellung "fenster" maximiert (Standard), Vollbild oder unveraendert.
   * Helfer-Ansicht: Vollbild wird beendet (das Fenster bleibt maximiert), damit Titelleiste
   * und Taskleiste wieder erreichbar sind.
   * @param einfach true fuer die einfache Ansicht.
   */
  private static void fenster(boolean einfach)
  {
    org.eclipse.swt.widgets.Shell shell = GUI.getShell();
    if (shell == null || shell.isDisposed())
      return;

    if (!einfach)
    {
      if (shell.getFullScreen())
      {
        shell.setFullScreen(false);
        shell.setMaximized(true);
      }
      return;
    }

    String modus = Stil.getFenster();
    if ("vollbild".equals(modus))
      shell.setFullScreen(true);
    else if ("maximiert".equals(modus))
      shell.setMaximized(true);
  }

  /**
   * Blendet die kleinen Knoepfe rechts in der Titelzeile der Seite aus (vor allem den
   * gruenen "Zurueck"-Pfeil, den Jameica bei jedem Seitenwechsel fest einfuegt).
   * Muss aus bind() der einfachen Seiten aufgerufen werden.
   *
   * Jameica baut die Knoepfe per asyncExec auf und macht sie dabei sichtbar. Unser
   * asyncExec kommt danach dran und blendet sie wieder aus. Beim naechsten Seitenwechsel
   * (z.B. in die Helfer-Ansicht) blendet Jameica sie von selbst wieder ein.
   * Nur sichtbar/unsichtbar - kein Eingriff ins Layout, damit das sicher wieder klappt.
   */
  public static void titelKnoepfeAusblenden()
  {
    GUI.getDisplay().asyncExec(() -> sicher(() -> {
      try
      {
        Object view = GUI.getView();
        java.lang.reflect.Field ft = view.getClass().getDeclaredField("titlePart");
        ft.setAccessible(true);
        Object titlePart = ft.get(view);
        if (titlePart == null)
          return;
        java.lang.reflect.Field fb = titlePart.getClass().getDeclaredField("panelButtons");
        fb.setAccessible(true);
        Object c = fb.get(titlePart);
        if (c instanceof org.eclipse.swt.widgets.Control && !((org.eclipse.swt.widgets.Control) c).isDisposed())
          ((org.eclipse.swt.widgets.Control) c).setVisible(false);
      }
      catch (Exception e)
      {
        throw new RuntimeException(e);
      }
    }));
  }

  /**
   * Blendet das Suchfeld oben rechts ("Suche... (CTRL+1)") ein oder aus.
   * Die Jameica-Suche zeigt ihre Ergebnisse im Statusfenster unten an - das ist in der
   * einfachen Ansicht unterdrueckt, die Suche wirkt dort also wirkungslos. Daher ausblenden.
   * Pfad (per Reflection): View.searchPart -> SearchPart.search (Eingabefeld) -> nach oben bis
   * zu dem Composite, das direkt in der Zeile unter der Titelzeile liegt.
   * @param sichtbar true zum Einblenden.
   * @return true, wenn etwas geaendert wurde.
   */
  private static boolean suche(boolean sichtbar)
  {
    try
    {
      Object view = GUI.getView();
      java.lang.reflect.Field fs = view.getClass().getDeclaredField("searchPart");
      fs.setAccessible(true);
      Object part = fs.get(view);
      if (part == null)
        return false;

      java.lang.reflect.Field fq = part.getClass().getDeclaredField("search");
      fq.setAccessible(true);
      Object input = fq.get(part);
      if (!(input instanceof de.willuhn.jameica.gui.input.Input))
        return false;
      org.eclipse.swt.widgets.Control c = ((de.willuhn.jameica.gui.input.Input) input).getControl();

      java.lang.reflect.Field fv = view.getClass().getDeclaredField("view");
      fv.setAccessible(true);
      Object viewComposite = fv.get(view);

      // Bis zu dem Composite hochgehen, dessen Grosseltern-Element der View-Bereich ist
      while (c != null && c.getParent() != null && c.getParent().getParent() != viewComposite)
        c = c.getParent();
      if (c == null || c.isDisposed() || c.getParent() == null || c.getVisible() == sichtbar)
        return false;

      c.setVisible(sichtbar);
      Object ld = c.getLayoutData();
      if (ld instanceof org.eclipse.swt.layout.GridData)
        ((org.eclipse.swt.layout.GridData) ld).exclude = !sichtbar;
      c.getParent().layout(true,true);
      return true;
    }
    catch (Throwable t)
    {
      Logger.warn("unable to toggle search field: " + t);
      return false;
    }
  }
}
