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
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;

import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.system.Settings;

/**
 * Zentrale Stelle fuer Schriften, Farben und "grosse" Bedienelemente.
 *
 * Die Grundschriftgroesse kann der Helfer in der Datei
 * <code>~/.jameica/cfg/de.stefaktiv.hibiscus.einfach.gui.Stil.properties</code>
 * ueber den Schluessel <code>schrift.groesse</code> anpassen (Standard: 16).
 */
public class Stil
{
  /** Einstellungen dieses Plugins. */
  public final static Settings SETTINGS = new Settings(Stil.class);

  static
  {
    uebernehmeAlteEinstellungen();
  }

  /**
   * Bis Version 1.2.1 hiess das Java-Paket "de.hibiscuseinfach". Damit lag die
   * Einstellungsdatei unter einem anderen Namen. Beim ersten Start mit der neuen
   * Version werden die alten Werte (Schriftgroesse, zuletzt gewaehltes Konto ...)
   * einmalig uebernommen.
   */
  private static void uebernehmeAlteEinstellungen()
  {
    try
    {
      if (SETTINGS.getAttributes().length > 0)
        return; // es gibt schon neue Einstellungen

      java.io.File alt = new java.io.File(de.willuhn.jameica.system.Application.getConfig().getConfigDir(),"de.hibiscuseinfach.gui.Stil.properties");
      if (!alt.isFile())
        return;

      java.util.Properties p = new java.util.Properties();
      try (java.io.InputStream is = new java.io.FileInputStream(alt))
      {
        p.load(is);
      }
      for (String key : p.stringPropertyNames())
        SETTINGS.setAttribute(key,p.getProperty(key));

      de.willuhn.logging.Logger.info("took over " + p.size() + " settings from " + alt.getName());
    }
    catch (Throwable t)
    {
      de.willuhn.logging.Logger.warn("unable to take over old settings: " + t);
    }
  }

  private static Font normal  = null;
  private static Font fett    = null;
  private static Font gross   = null;
  private static Font knopf   = null;

  private static Color rot    = null;
  private static Color gruen  = null;
  private static Color grau   = null;
  private static Color weiss  = null;
  private static Color hell   = null;

  private static org.eclipse.swt.graphics.Image schliessen = null;
  private static org.eclipse.swt.graphics.Image haken      = null;
  private static org.eclipse.swt.graphics.Image brief      = null;
  private static int briefAnzahl = -1;

  /**
   * Liefert die Grundschriftgroesse in Punkt.
   * @return Grundschriftgroesse.
   */
  public static int getGroesse()
  {
    int i = SETTINGS.getInt("schrift.groesse",16);
    if (i < 10 || i > 40)
      i = 16;
    return i;
  }

  private static Font create(int size, int style)
  {
    Display d = GUI.getDisplay();
    FontData[] fd = d.getSystemFont().getFontData();
    String name = fd != null && fd.length > 0 ? fd[0].getName() : "Arial";
    return new Font(d,name,size,style);
  }

  /** @return normale, grosse Schrift fuer Texte und Tabellen. */
  public static Font normal()
  {
    if (normal == null || normal.isDisposed())
      normal = create(getGroesse(),SWT.NORMAL);
    return normal;
  }

  /** @return fette Schrift in normaler Groesse. */
  public static Font fett()
  {
    if (fett == null || fett.isDisposed())
      fett = create(getGroesse(),SWT.BOLD);
    return fett;
  }

  /** @return extra grosse, fette Schrift fuer Ueberschriften und den Kontostand. */
  public static Font gross()
  {
    if (gross == null || gross.isDisposed())
      gross = create(getGroesse() + 8,SWT.BOLD);
    return gross;
  }

  /** @return Schrift fuer Knoepfe. */
  public static Font knopf()
  {
    if (knopf == null || knopf.isDisposed())
      knopf = create(getGroesse() + 2,SWT.BOLD);
    return knopf;
  }

  /** @return dunkles Rot fuer Ausgaben (gut lesbar, nicht grell). */
  public static Color rot()
  {
    if (rot == null || rot.isDisposed())
      rot = new Color(GUI.getDisplay(),170,0,0);
    return rot;
  }

  /** @return dunkles Gruen fuer Eingaenge. */
  public static Color gruen()
  {
    if (gruen == null || gruen.isDisposed())
      gruen = new Color(GUI.getDisplay(),0,110,0);
    return gruen;
  }

  /** @return Grau fuer Hinweise und vorgemerkte Umsaetze. */
  public static Color grau()
  {
    if (grau == null || grau.isDisposed())
      grau = new Color(GUI.getDisplay(),100,100,100);
    return grau;
  }

  /** @return Weiss. */
  public static Color weiss()
  {
    if (weiss == null || weiss.isDisposed())
      weiss = new Color(GUI.getDisplay(),255,255,255);
    return weiss;
  }

  /** @return sehr helles Grau fuer jede zweite Tabellenzeile. */
  public static Color hell()
  {
    if (hell == null || hell.isDisposed())
      hell = new Color(GUI.getDisplay(),238,242,248);
    return hell;
  }

  /**
   * Erzeugt einen grossen Knopf.
   * @param parent Eltern-Element.
   * @param text Beschriftung.
   * @return der Knopf.
   */
  public static Button knopf(Composite parent, String text)
  {
    // Mehrzeilige Beschriftung (mit "\n") ist moeglich - der Knopf wird dann entsprechend hoeher
    int zeilen = text.split("\n").length;
    Button b = new Button(parent,SWT.PUSH | SWT.WRAP);
    b.setText(zeilen > 1 ? text : "   " + text + "   ");
    b.setFont(knopf());
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.heightHint = getGroesse() * (zeilen > 1 ? 2 + 2 * zeilen : 4);
    b.setLayoutData(gd);
    return b;
  }

  /**
   * Erzeugt einen grossen, aber flacheren Knopf mit einzeiliger Beschriftung
   * (fuer die Hauptseite, damit mehr Platz fuer die Umsatzliste bleibt).
   * @param parent Eltern-Element.
   * @param text Beschriftung (einzeilig).
   * @return der Knopf.
   */
  public static Button knopfEinzeilig(Composite parent, String text)
  {
    Button b = new Button(parent,SWT.PUSH);
    b.setText("  " + text + "  ");
    b.setFont(knopf());
    GridData gd = new GridData(GridData.FILL_HORIZONTAL);
    gd.heightHint = getGroesse() * 3;
    b.setLayoutData(gd);
    return b;
  }

  /**
   * Erzeugt einen eher unauffaelligen Knopf in normaler Schrift (z.Bsp. fuer den Helfer).
   * @param parent Eltern-Element.
   * @param text Beschriftung.
   * @return der Knopf.
   */
  public static Button kleinerKnopf(Composite parent, String text)
  {
    Button b = new Button(parent,SWT.PUSH);
    b.setText(" " + text + " ");
    return b;
  }

  /**
   * Bereitet einen Text fuer eine Beschriftung (Label) vor: SWT behandelt "&" dort als
   * Markierung fuer ein Tastenkuerzel und blendet es aus ("Mueller & Soehne" wuerde als
   * "Mueller  Soehne" angezeigt). Daher "&" verdoppeln - so wird es normal angezeigt.
   * @param text der Text (darf NULL sein).
   * @return der vorbereitete Text, niemals NULL.
   */
  public static String ohneKuerzel(String text)
  {
    return text == null ? "" : text.replace("&","&&");
  }

  /**
   * Erzeugt ein Text-Label.
   * @param parent Eltern-Element.
   * @param text Text.
   * @param font Schrift.
   * @return das Label.
   */
  public static Label label(Composite parent, String text, Font font)
  {
    Label l = new Label(parent,SWT.WRAP);
    l.setText(ohneKuerzel(text));
    l.setFont(font);
    return l;
  }

  /**
   * @return true, wenn die Spalte "Geprueft" in der Umsatzliste angezeigt werden soll (Standard: nein).
   */
  public static boolean isSpalteGeprueft()
  {
    return SETTINGS.getBoolean("spalte.geprueft",false);
  }

  /**
   * Schaltet die Spalte "Geprueft" um.
   * @param b true zum Einblenden.
   */
  public static void setSpalteGeprueft(boolean b)
  {
    SETTINGS.setAttribute("spalte.geprueft",b);
  }

  /**
   * Liefert den Fenstermodus der einfachen Ansicht.
   * @return "maximiert" (Standard), "vollbild" oder "normal".
   */
  public static String getFenster()
  {
    String s = SETTINGS.getString("fenster","maximiert");
    if ("vollbild".equalsIgnoreCase(s) || "normal".equalsIgnoreCase(s))
      return s.toLowerCase();
    return "maximiert";
  }

  /**
   * Liefert ein gut erkennbares rotes Kreis-Symbol mit weissem X (fuer "Programm schliessen").
   * Bewusst selbst gezeichnet statt als Schriftzeichen, weil nicht jede Windows-Schrift
   * die Symbole enthaelt.
   * @return das Bild.
   */
  public static org.eclipse.swt.graphics.Image bildSchliessen()
  {
    if (schliessen != null && !schliessen.isDisposed())
      return schliessen;

    int g = getGroesse() * 2;
    Color bg = GUI.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND);
    org.eclipse.swt.graphics.Image img = leer(g,bg);
    org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(img);
    try
    {
      gc.setAntialias(SWT.ON);
      Color rotHell = new Color(GUI.getDisplay(),205,30,30);
      gc.setBackground(rotHell);
      gc.fillOval(0,0,g - 1,g - 1);
      rotHell.dispose();

      gc.setForeground(weiss());
      gc.setLineWidth(Math.max(3,g / 7));
      gc.setLineCap(SWT.CAP_ROUND);
      int r = g * 3 / 10;
      gc.drawLine(r,r,g - 1 - r,g - 1 - r);
      gc.drawLine(g - 1 - r,r,r,g - 1 - r);
    }
    finally
    {
      gc.dispose();
    }
    schliessen = transparent(img,bg);
    return schliessen;
  }

  /**
   * Liefert ein gruenes Haekchen (fuer die Spalte "Geprueft").
   * @return das Bild.
   */
  public static org.eclipse.swt.graphics.Image bildHaken()
  {
    if (haken != null && !haken.isDisposed())
      return haken;

    int g = getGroesse();
    Color bg = weiss();
    org.eclipse.swt.graphics.Image img = leer(g,bg);
    org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(img);
    try
    {
      // ohne Kantenglaettung, damit auf hellgrau hinterlegten Zeilen kein weisser Rand entsteht
      gc.setAntialias(SWT.OFF);
      gc.setForeground(gruen());
      gc.setLineWidth(Math.max(2,g / 6));
      gc.setLineCap(SWT.CAP_ROUND);
      gc.drawPolyline(new int[]{g / 6, g / 2, g * 5 / 12, g * 3 / 4, g * 5 / 6, g / 5});
    }
    finally
    {
      gc.dispose();
    }
    haken = transparent(img,bg);
    return haken;
  }

  /**
   * Erzeugt ein quadratisches Bild, gefuellt mit der Hintergrundfarbe.
   */
  private static org.eclipse.swt.graphics.Image leer(int g, Color bg)
  {
    org.eclipse.swt.graphics.Image img = new org.eclipse.swt.graphics.Image(GUI.getDisplay(),g,g);
    org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(img);
    gc.setBackground(bg);
    gc.fillRectangle(0,0,g,g);
    gc.dispose();
    return img;
  }

  /**
   * Macht die Hintergrundfarbe des Bildes transparent (robuster als Alpha-Kanal,
   * der beim Zeichnen per GC nicht auf allen Systemen gepflegt wird).
   */
  private static org.eclipse.swt.graphics.Image transparent(org.eclipse.swt.graphics.Image img, Color bg)
  {
    org.eclipse.swt.graphics.ImageData d = img.getImageData();
    d.transparentPixel = d.palette.getPixel(bg.getRGB());
    img.dispose();
    return new org.eclipse.swt.graphics.Image(GUI.getDisplay(),d);
  }

  /**
   * Liefert einen grossen Briefumschlag (fuer "Nachrichten der Bank").
   * Bei ungelesenen Nachrichten mit rotem Kreis und der Anzahl oben rechts.
   * @param ungelesen Anzahl ungelesener Nachrichten.
   * @return das Bild.
   */
  public static org.eclipse.swt.graphics.Image bildBrief(int ungelesen)
  {
    int n = Math.max(0,ungelesen);
    if (brief != null && !brief.isDisposed() && briefAnzahl == n)
      return brief;
    if (brief != null && !brief.isDisposed())
      brief.dispose();

    int g = getGroesse();
    int w = g * 3, h = g * 2 + g / 2;
    Color bg = GUI.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND);
    org.eclipse.swt.graphics.Image img = new org.eclipse.swt.graphics.Image(GUI.getDisplay(),w,h);
    org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(img);
    try
    {
      gc.setBackground(bg);
      gc.fillRectangle(0,0,w,h);
      gc.setAntialias(SWT.ON);

      // Umschlag
      int x0 = 1, y0 = g / 2, x1 = w - g / 2, y1 = h - 2;
      gc.setBackground(weiss());
      gc.fillRectangle(x0,y0,x1 - x0,y1 - y0);
      Color linie = new Color(GUI.getDisplay(),60,60,60);
      gc.setForeground(linie);
      gc.setLineWidth(Math.max(2,g / 8));
      gc.drawRectangle(x0,y0,x1 - x0,y1 - y0);
      gc.drawPolyline(new int[]{x0,y0,(x0 + x1) / 2,(y0 + y1) / 2 + g / 6,x1,y0});
      linie.dispose();

      // Anzahl ungelesener Nachrichten
      if (n > 0)
      {
        int d = g + g / 2;
        Color rotHell = new Color(GUI.getDisplay(),205,30,30);
        gc.setBackground(rotHell);
        gc.fillOval(w - d - 1,0,d,d);
        rotHell.dispose();
        org.eclipse.swt.graphics.Font f = create(Math.max(8,g - 4),SWT.BOLD);
        gc.setFont(f);
        gc.setForeground(weiss());
        String t = n > 9 ? "9+" : String.valueOf(n);
        org.eclipse.swt.graphics.Point p = gc.textExtent(t);
        gc.drawText(t,w - d - 1 + (d - p.x) / 2,(d - p.y) / 2,true);
        f.dispose();
      }
    }
    finally
    {
      gc.dispose();
    }
    brief = transparent(img,bg);
    briefAnzahl = n;
    return brief;
  }
}
