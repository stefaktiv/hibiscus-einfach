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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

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

import de.stefaktiv.hibiscus.einfach.EinfachPlugin;
import de.stefaktiv.hibiscus.einfach.passwort.Programmpasswort;
import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.dialogs.AbstractDialog;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Helfer-Funktion: richtet das grosse Fenster fuer das Master-Passwort ("Programmpasswort") ein.
 *
 * Jameica fragt das Master-Passwort ab, bevor Plugins geladen werden. Deshalb geht es nur
 * ueber den Jameica-Startparameter {@code -P <befehl>}. Diese Funktion legt auf Knopfdruck
 * eine kleine Startdatei an (Windows: .bat, sonst .sh), die das Fenster
 * {@link Programmpasswort} aufruft, und zeigt, was in die Verknuepfung eingetragen werden muss.
 * Erreichbar ueber den Navigationsbaum (Helfer-Ansicht).
 */
public class PasswortFenster implements Action
{
  @Override
  public void handleAction(Object context) throws ApplicationException
  {
    try
    {
      new Dialog().open();
    }
    catch (Exception e)
    {
      Logger.debug("dialog closed: " + e.getMessage());
    }
  }

  private static boolean windows()
  {
    return System.getProperty("os.name","").toLowerCase().contains("win");
  }

  /**
   * @return die Startdatei im Jameica-Benutzerordner.
   */
  static File startdatei()
  {
    return new File(Application.getConfig().getWorkDir(),windows() ? "programmpasswort.bat" : "programmpasswort.sh");
  }

  /**
   * @return Pfad zur Jar-Datei dieses Plugins.
   */
  private static String jar()
  {
    String dir = Application.getPluginLoader().getManifest(EinfachPlugin.class).getPluginDir();
    return new File(dir,"hibiscus.einfach.jar").getAbsolutePath();
  }

  /**
   * @return Pfad zu dem Java, mit dem Jameica gerade laeuft.
   */
  private static String java()
  {
    return new File(new File(System.getProperty("java.home"),"bin"),windows() ? "java.exe" : "java").getAbsolutePath();
  }

  /**
   * Schreibt die Startdatei.
   */
  static File anlegen() throws Exception
  {
    File f = startdatei();
    String klasse = Programmpasswort.class.getName();
    String workdir = new File(Application.getConfig().getWorkDir()).getAbsolutePath();
    String inhalt;
    Charset cs = StandardCharsets.UTF_8;
    if (windows())
    {
      // "exit %ERRORLEVEL%": Jameica muss den Rueckgabewert sicher erhalten
      inhalt = "@echo off\r\n" +
               "rem Grosses Fenster fuer das Programmpasswort (Plugin hibiscus.einfach)\r\n" +
               "\"" + java() + "\" -cp \"" + jar() + "\" " + klasse + " -f \"" + workdir + "\" %*\r\n" +
               "exit %ERRORLEVEL%\r\n";
      try
      {
        cs = Charset.forName("IBM850"); // Zeichensatz der Windows-Eingabeaufforderung (Umlaute in Pfaden)
      }
      catch (Exception e)
      {
        cs = Charset.defaultCharset();
      }
    }
    else
    {
      inhalt = "#!/bin/sh\n" +
               "# Grosses Fenster fuer das Programmpasswort (Plugin hibiscus.einfach)\n" +
               "exec \"" + java() + "\" -cp \"" + jar() + "\" " + klasse + " -f \"" + workdir + "\" \"$@\"\n";
    }
    byte[] daten = inhalt.getBytes(cs); // erst kodieren, dann schreiben
    Files.write(f.toPath(),daten);
    if (!windows())
      f.setExecutable(true,false);
    Logger.info("created password window launcher " + f);
    return f;
  }

  /**
   * Der Text fuer den Helfer: was in die Verknuepfung gehoert.
   */
  static String anleitung(File f)
  {
    String pfad = f.getAbsolutePath();
    StringBuilder sb = new StringBuilder();
    if (windows())
    {
      sb.append("1. Rechte Maustaste auf die Verknüpfung, mit der Hibiscus gestartet wird → „Eigenschaften“.\n");
      sb.append("2. Im Feld „Ziel“ ganz hinten (nach einem Leerzeichen) anhängen:\n\n");
      sb.append("     -P ").append(pfad).append("\n\n");
      sb.append("   Beispiel:  \"C:\\Program Files\\Jameica\\jameica-win64.exe\" -P ").append(pfad).append("\n\n");
    }
    else
    {
      sb.append("1. Den Starter von Jameica öffnen (z. B. die .desktop-Datei).\n");
      sb.append("2. Beim Aufruf von Jameica hinten anhängen:\n\n");
      sb.append("     -P ").append(pfad).append("\n\n");
      sb.append("   Beispiel:  jameica.sh -P ").append(pfad).append("\n\n");
    }
    sb.append("3. Einen eventuell vorhandenen Zusatz „-p …“ oder „-w …“ entfernen.\n\n");
    if (pfad.contains(" "))
    {
      sb.append("ACHTUNG: Der Pfad enthält ein Leerzeichen. Jameica kann ihn dann nicht aufrufen.\n");
      sb.append("Bitte die Datei in einen Ordner ohne Leerzeichen kopieren (z. B. C:\\Jameica) und diesen Pfad eintragen.\n\n");
    }
    sb.append("Wird das Fenster abgebrochen oder fünfmal ein falsches Passwort eingegeben, erscheint ");
    sb.append("wie bisher das normale Passwort-Fenster von Jameica.\n\n");
    sb.append("Die Bezeichnung „Programmpasswort“ lässt sich in der Einstellungsdatei mit ");
    sb.append("„passwort.bezeichnung=…“ ändern; die Schriftgröße folgt „schrift.groesse“.\n\n");
    sb.append("Hinweis: Mit „-P“ (anders als mit „-p“) bleibt in Hibiscus die Einstellung ");
    sb.append("„PIN-Eingaben permanent speichern“ möglich.");
    return sb.toString();
  }

  /**
   * Fuehrt die Startdatei im Testmodus aus (zeigt das Fenster, gibt nur "OK" zurueck).
   * @return true, wenn das richtige Passwort eingegeben wurde.
   */
  static boolean ausprobieren(File f) throws Exception
  {
    ProcessBuilder pb = new ProcessBuilder(f.getAbsolutePath(),"-test");
    pb.redirectErrorStream(false);
    Process p = pb.start();
    p.getOutputStream().close();
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    try (InputStream is = p.getInputStream())
    {
      is.transferTo(bos);
    }
    int code = p.waitFor();
    return code == 0 && "OK".equals(bos.toString(StandardCharsets.UTF_8).trim());
  }

  /**
   * Der Einrichtungs-Dialog.
   */
  private static class Dialog extends AbstractDialog<Object>
  {
    private Dialog()
    {
      super(POSITION_CENTER,true);
      setTitle("Großes Fenster für das Programmpasswort");
      setSize(Stil.getGroesse() * 60,Stil.getGroesse() * 42);
    }

    @Override
    protected void paint(Composite parent) throws Exception
    {
      Composite c = new Composite(parent,SWT.NONE);
      GridLayout gl = new GridLayout(4,false);
      gl.marginWidth = 15;
      gl.marginHeight = 15;
      gl.verticalSpacing = 12;
      c.setLayout(gl);
      c.setLayoutData(new GridData(GridData.FILL_BOTH));

      Label u = Stil.label(c,"Großes Fenster für das Programmpasswort",Stil.gross());
      GridData gdU = new GridData(GridData.FILL_HORIZONTAL);
      gdU.horizontalSpan = 4;
      u.setLayoutData(gdU);

      Label erkl = Stil.label(c,"Beim Start fragt Jameica nach dem Master-Passwort – in einem kleinen Fenster, noch bevor "
          + "dieses Plugin geladen ist. Stattdessen kann ein großes Fenster „Bitte geben Sie Ihr Programmpasswort ein“ "
          + "erscheinen. Dazu wird eine kleine Startdatei angelegt und in der Verknüpfung eingetragen.",Stil.normal());
      GridData gdE = new GridData(GridData.FILL_HORIZONTAL);
      gdE.horizontalSpan = 4;
      gdE.widthHint = Stil.getGroesse() * 50;
      erkl.setLayoutData(gdE);

      final File f = startdatei();
      final Text text = new Text(c,SWT.MULTI | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL | SWT.BORDER);
      text.setFont(Stil.normal());
      text.setText(f.isFile() ? anleitung(f) : "Noch keine Startdatei angelegt. Bitte auf „Startdatei anlegen“ klicken.");
      GridData gdT = new GridData(GridData.FILL_BOTH);
      gdT.horizontalSpan = 4;
      text.setLayoutData(gdT);

      final Label ergebnis = Stil.label(c,"",Stil.fett());
      GridData gdR = new GridData(GridData.FILL_HORIZONTAL);
      gdR.horizontalSpan = 4;
      ergebnis.setLayoutData(gdR);

      Button anlegen = Stil.kleinerKnopf(c,f.isFile() ? "Startdatei neu anlegen" : "Startdatei anlegen");
      anlegen.setFont(Stil.normal());
      Button ausprobieren = Stil.kleinerKnopf(c,"Fenster ausprobieren");
      ausprobieren.setFont(Stil.normal());
      ausprobieren.setEnabled(f.isFile());
      Button kopieren = Stil.kleinerKnopf(c,"Text kopieren");
      kopieren.setFont(Stil.normal());

      anlegen.addListener(SWT.Selection,e -> {
        try
        {
          File neu = anlegen();
          text.setText(anleitung(neu));
          ergebnis.setText(Stil.ohneKuerzel("Startdatei angelegt: " + neu.getAbsolutePath()));
          ergebnis.setForeground(Stil.gruen());
          ausprobieren.setEnabled(true);
        }
        catch (Exception ex)
        {
          Logger.error("unable to create launcher",ex);
          ergebnis.setText(Stil.ohneKuerzel("Die Startdatei konnte nicht angelegt werden: " + ex.getMessage()));
          ergebnis.setForeground(Stil.rot());
        }
        c.layout(true,true);
      });

      ausprobieren.addListener(SWT.Selection,e -> {
        ausprobieren.setEnabled(false);
        ergebnis.setText(Stil.ohneKuerzel("Das Fenster wird geöffnet – bitte das Programmpasswort eingeben ..."));
        ergebnis.setForeground(Stil.grau());
        Thread t = new Thread(() -> {
          boolean ok = false;
          String fehler = null;
          try
          {
            ok = ausprobieren(startdatei());
          }
          catch (Exception ex)
          {
            fehler = ex.getMessage();
            Logger.error("unable to test password window",ex);
          }
          final boolean fOk = ok;
          final String fFehler = fehler;
          GUI.getDisplay().asyncExec(() -> {
            if (ergebnis.isDisposed())
              return;
            ausprobieren.setEnabled(true);
            if (fOk)
            {
              ergebnis.setText(Stil.ohneKuerzel("Das Fenster funktioniert, das Passwort war richtig."));
              ergebnis.setForeground(Stil.gruen());
            }
            else
            {
              ergebnis.setText(fFehler != null ? "Das Fenster ließ sich nicht starten: " + fFehler
                                               : "Abgebrochen oder Passwort falsch.");
              ergebnis.setForeground(Stil.rot());
            }
            c.layout(true,true);
          });
        },"hibiscus.einfach.passworttest");
        t.setDaemon(true);
        t.start();
      });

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

      Button schliessen = Stil.kleinerKnopf(c,"Schließen");
      schliessen.setFont(Stil.fett());
      schliessen.setLayoutData(new GridData(GridData.HORIZONTAL_ALIGN_END | GridData.GRAB_HORIZONTAL));
      schliessen.addListener(SWT.Selection,e -> close());
    }

    @Override
    protected Object getData() throws Exception
    {
      return null;
    }
  }
}
