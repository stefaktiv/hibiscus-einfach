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
package de.stefaktiv.hibiscus.einfach.passwort;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Grosses Fenster fuer das Master-Passwort von Jameica ("Programmpasswort").
 *
 * <p>Jameica fragt das Master-Passwort ab, <b>bevor</b> Plugins geladen werden. Das Plugin
 * kann das Jameica-Fenster daher nicht veraendern. Jameica bietet aber den Startparameter
 * {@code -P <befehl>}: Der Befehl wird beim Start ausgefuehrt, seine Ausgabe dient als
 * Master-Passwort. Diese Klasse ist ein solcher Befehl. Sie
 * <ul>
 *   <li>zeigt ein grosses, einfaches Fenster ("Bitte geben Sie Ihr Programmpasswort ein"),</li>
 *   <li>prueft das Passwort selbst am Schluesselspeicher von Jameica (cfg/jameica.keystore) -
 *       genau so, wie Jameica es auch tut,</li>
 *   <li>gibt es nur bei Erfolg aus (Rueckgabewert 0).</li>
 * </ul>
 * Bei Abbruch, zu vielen Fehlversuchen oder sonstigen Problemen endet sie mit Rueckgabewert 1.
 * Jameica zeigt dann wie gewohnt sein eigenes Passwort-Fenster - man kommt also nie
 * schlechter weg als ohne dieses Fenster.
 *
 * <p>Diese Klasse verwendet bewusst nur Java-Bordmittel (Swing), keine Jameica- oder
 * SWT-Klassen: Sie laeuft in einem eigenen kleinen Java-Prozess, bevor Jameica fertig ist.
 *
 * <p>Aufruf: {@code java -cp hibiscus.einfach.jar de.stefaktiv.hibiscus.einfach.passwort.Programmpasswort
 * [-f <Jameica-Benutzerordner>] [-test]}
 * <br>{@code -test}: prueft nur und gibt "OK" statt des Passworts aus (zum Ausprobieren).
 */
public class Programmpasswort
{
  /** So viele Versuche, danach uebernimmt das Fenster von Jameica. */
  private final static int MAX_VERSUCHE = 5;

  private final File keystore;
  private final boolean test;
  private final int schrift;
  private final String bezeichnung;

  private JFrame frame;
  private JPasswordField feld;
  private JLabel fehler;
  private JLabel feststell;
  private int versuche = 0;

  /** Das Ergebnis (nur bei Erfolg gesetzt). */
  private char[] ergebnis = null;
  private final CountDownLatch fertig = new CountDownLatch(1);

  /**
   * Startpunkt.
   * @param args siehe Klassenbeschreibung.
   */
  public static void main(String[] args)
  {
    // Die Ausgabe muss sauber bleiben - sie wird von Jameica als Passwort gelesen.
    PrintStream out = new PrintStream(System.out,true,StandardCharsets.UTF_8);
    System.setOut(System.err); // versehentliche Ausgaben (z.B. von Swing) landen nicht im Passwort
    int code = 1;
    try
    {
      String workdir = null;
      boolean test = false;
      for (int i=0;i<args.length;++i)
      {
        if ("-f".equals(args[i]) && i + 1 < args.length)
          workdir = args[++i];
        else if ("-test".equals(args[i]))
          test = true;
      }
      if (workdir == null || workdir.trim().length() == 0)
        workdir = System.getProperty("user.home") + File.separator + ".jameica";

      File ks = new File(new File(workdir,"cfg"),"jameica.keystore");
      if (!ks.isFile())
      {
        // z.B. allererster Start: Dann muss Jameica das Passwort selbst neu anlegen.
        System.err.println("keystore not found: " + ks);
      }
      else if (GraphicsEnvironment.isHeadless())
      {
        System.err.println("no display available");
      }
      else
      {
        Programmpasswort p = new Programmpasswort(ks,test,new File(workdir,"cfg"));
        char[] pw = p.abfragen();
        if (pw != null)
        {
          out.print(test ? "OK" : new String(pw));
          out.flush();
          Arrays.fill(pw,' ');
          code = 0;
        }
      }
    }
    catch (Throwable t)
    {
      System.err.println("error: " + t);
    }

    // Wichtig: Jameica liest die Ausgabe mit einem Scanner, der bei einer leeren Ausgabe
    // einen Fehler wirft. Bei einem Fehlschlag deshalb ein Platzhalter-Zeichen ausgeben -
    // wegen des Rueckgabewertes 1 verwirft Jameica es und zeigt sein eigenes Fenster.
    if (code != 0)
    {
      out.print("-");
      out.flush();
    }
    System.exit(code);
  }

  /**
   * ct.
   */
  private Programmpasswort(File keystore, boolean test, File cfg)
  {
    this.keystore = keystore;
    this.test = test;

    // Schriftgroesse und Bezeichnung aus den Einstellungen des Plugins
    int groesse = 16;
    String bez = "Programmpasswort";
    try
    {
      File f = new File(cfg,"de.stefaktiv.hibiscus.einfach.gui.Stil.properties");
      if (f.isFile())
      {
        Properties p = new Properties();
        try (InputStream is = new FileInputStream(f))
        {
          p.load(is);
        }
        groesse = Integer.parseInt(p.getProperty("schrift.groesse","16").trim());
        String b = p.getProperty("passwort.bezeichnung");
        if (b != null && b.trim().length() > 0)
          bez = b.trim();
      }
    }
    catch (Exception e)
    {
      // Standardwerte verwenden
    }
    if (groesse < 10 || groesse > 40)
      groesse = 16;
    // Punkt -> Pixel (Swing rechnet mit 72 dpi)
    int dpi = 96;
    try
    {
      dpi = Toolkit.getDefaultToolkit().getScreenResolution();
    }
    catch (Throwable t)
    {
      // 96 dpi annehmen
    }
    this.schrift = Math.round(groesse * Math.max(72,dpi) / 72f);
    this.bezeichnung = bez;
  }

  /**
   * Zeigt das Fenster und wartet auf die Eingabe.
   * @return das gepruefte Passwort oder NULL bei Abbruch.
   * @throws Exception
   */
  private char[] abfragen() throws Exception
  {
    SwingUtilities.invokeAndWait(() -> aufbauen());
    this.fertig.await();
    SwingUtilities.invokeAndWait(() -> this.frame.dispose());
    return this.ergebnis;
  }

  private Font font(int style, int plus)
  {
    return new Font(Font.SANS_SERIF,style,this.schrift + plus);
  }

  /**
   * Baut das Fenster auf.
   */
  private void aufbauen()
  {
    try
    {
      UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
    }
    catch (Exception e)
    {
      // Standard-Aussehen
    }

    int g = this.schrift;
    this.frame = new JFrame("Hibiscus – " + this.bezeichnung);
    this.frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    this.frame.addWindowListener(new WindowAdapter() {
      @Override
      public void windowClosing(WindowEvent e)
      {
        abbrechen();
      }
    });

    JPanel p = new JPanel(new GridBagLayout());
    p.setBorder(BorderFactory.createEmptyBorder(g,g + g / 2,g,g + g / 2));
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.gridwidth = 2;
    c.fill = GridBagConstraints.HORIZONTAL;
    c.anchor = GridBagConstraints.WEST;
    c.weightx = 1;

    JLabel ueberschrift = new JLabel("Willkommen");
    ueberschrift.setFont(font(Font.BOLD,g / 2));
    c.gridy = 0;
    c.insets = new Insets(0,0,g / 2,0);
    p.add(ueberschrift,c);

    JLabel text = new JLabel("Bitte geben Sie Ihr " + this.bezeichnung + " ein.");
    text.setFont(font(Font.PLAIN,0));
    c.gridy = 1;
    c.insets = new Insets(0,0,g / 2,0);
    p.add(text,c);

    this.feld = new JPasswordField(18);
    this.feld.setFont(font(Font.PLAIN,g / 2));
    this.feld.setPreferredSize(new Dimension(g * 27,g * 2 + g / 2));
    this.feld.addActionListener(e -> pruefen()); // Enter
    this.feld.addKeyListener(new KeyAdapter() {
      @Override
      public void keyReleased(KeyEvent e)
      {
        feststelltaste();
      }
      @Override
      public void keyPressed(KeyEvent e)
      {
        if (e.getKeyCode() == KeyEvent.VK_ESCAPE)
          abbrechen();
      }
    });
    c.gridy = 2;
    c.insets = new Insets(0,0,g / 3,0);
    p.add(this.feld,c);

    JCheckBox zeigen = new JCheckBox("Passwort beim Tippen anzeigen");
    zeigen.setFont(font(Font.PLAIN,-2));
    final char echo = this.feld.getEchoChar();
    zeigen.addActionListener(e -> {
      this.feld.setEchoChar(zeigen.isSelected() ? (char) 0 : echo);
      this.feld.requestFocusInWindow();
    });
    c.gridy = 3;
    c.insets = new Insets(0,0,g / 3,0);
    p.add(zeigen,c);

    Color rot = new Color(170,0,0);
    this.feststell = new JLabel(" ");
    this.feststell.setFont(font(Font.BOLD,-2));
    this.feststell.setForeground(rot);
    c.gridy = 4;
    c.insets = new Insets(0,0,0,0);
    p.add(this.feststell,c);

    this.fehler = new JLabel(" ");
    this.fehler.setFont(font(Font.BOLD,-2));
    this.fehler.setForeground(rot);
    c.gridy = 5;
    c.insets = new Insets(0,0,g,0);
    p.add(this.fehler,c);

    JPanel knoepfe = new JPanel(new java.awt.GridLayout(1,2,g,0));
    JButton abbrechen = new JButton("Abbrechen");
    abbrechen.setFont(font(Font.BOLD,2));
    abbrechen.addActionListener(e -> abbrechen());
    JButton weiter = new JButton("Weiter");
    weiter.setFont(font(Font.BOLD,2));
    weiter.addActionListener(e -> pruefen());
    knoepfe.add(abbrechen);
    knoepfe.add(weiter);
    knoepfe.setPreferredSize(new Dimension(g * 27,g * 3));
    c.gridy = 6;
    c.insets = new Insets(0,0,0,0);
    p.add(knoepfe,c);

    this.frame.getContentPane().setLayout(new BorderLayout());
    this.frame.getContentPane().add(p,BorderLayout.CENTER);
    this.frame.getRootPane().setDefaultButton(weiter);
    this.frame.pack();
    this.frame.setResizable(false);
    this.frame.setLocationRelativeTo(null);
    this.frame.setAlwaysOnTop(true); // nicht hinter dem Startbild von Jameica verschwinden
    this.frame.setVisible(true);
    this.frame.toFront();
    this.feld.requestFocusInWindow();
    feststelltaste();
  }

  /**
   * Warnt, wenn die Feststelltaste (Grossbuchstaben) eingeschaltet ist.
   */
  private void feststelltaste()
  {
    boolean an = false;
    try
    {
      an = Toolkit.getDefaultToolkit().getLockingKeyState(KeyEvent.VK_CAPS_LOCK);
    }
    catch (Throwable t)
    {
      // nicht auf allen Systemen ermittelbar
    }
    this.feststell.setText(an ? "Achtung: Die Feststelltaste (Großbuchstaben) ist eingeschaltet." : " ");
  }

  /**
   * Prueft das eingegebene Passwort am Schluesselspeicher von Jameica.
   */
  private void pruefen()
  {
    char[] pw = this.feld.getPassword();
    if (pw.length == 0)
    {
      this.fehler.setText("Bitte geben Sie Ihr " + this.bezeichnung + " ein.");
      this.feld.requestFocusInWindow();
      return;
    }
    if (richtig(pw))
    {
      this.ergebnis = pw;
      this.fertig.countDown();
      return;
    }
    Arrays.fill(pw,' ');
    this.versuche++;
    if (this.versuche >= MAX_VERSUCHE)
    {
      abbrechen(); // Jameica fragt dann selbst
      return;
    }
    this.fehler.setText("Das Passwort stimmt nicht. Bitte versuchen Sie es noch einmal.");
    this.feld.setText("");
    this.feld.requestFocusInWindow();
    this.frame.pack();
  }

  /**
   * Genau die Pruefung, die auch Jameica beim Start vornimmt: Laesst sich der
   * Schluesselspeicher mit diesem Passwort oeffnen?
   */
  private boolean richtig(char[] pw)
  {
    try (InputStream is = new BufferedInputStream(new FileInputStream(this.keystore)))
    {
      KeyStore ks = KeyStore.getInstance("JKS");
      ks.load(is,pw);
      return true;
    }
    catch (Exception e)
    {
      return false;
    }
  }

  private void abbrechen()
  {
    this.ergebnis = null;
    this.fertig.countDown();
  }
}
