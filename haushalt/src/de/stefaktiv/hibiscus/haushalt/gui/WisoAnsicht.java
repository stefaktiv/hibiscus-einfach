/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.lang.reflect.Field;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;

import de.willuhn.jameica.gui.Action;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.Navigation;
import de.willuhn.jameica.gui.util.Font;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.messaging.StatusBarMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.jameica.system.Customizing;
import de.willuhn.jameica.system.Settings;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/**
 * Ansicht mit dem Aufbau von WISO Mein Geld: links Konten und Programmbereiche statt der Navigation von Jameica, rechts
 * die Startseite mit den Konten in Bloecken. Hibiscus selbst bleibt unveraendert, der Navigationsbaum von Jameica wird
 * nur ausgeblendet.
 */
public final class WisoAnsicht
{
  static final Settings EINSTELLUNGEN = new Settings(WisoAnsicht.class);
  private static final String AKTIV = "aktiv";
  private static final String HIBISCUS = "de.willuhn.jameica.hbci.gui.action.";

  private static Tree eigene;
  /** Die Konten, die gerade in der Navigation stehen. */
  private static String konten;

  private WisoAnsicht()
  {
  }

  static boolean aktiv()
  {
    return eigene != null && !eigene.isDisposed();
  }

  public static void ein()
  {
    if (!aktiv())
      leiste();
    GUI.startView(Startseite.class, null);
  }

  /** Klappt es nicht, bleibt die Navigation von Jameica sichtbar. */
  private static void leiste()
  {
    try
    {
      // Die Einfache Ansicht blendet den ganzen Bereich aus
      if (Customizing.SETTINGS.getBoolean("application.hidenavigation", false))
      {
        Customizing.SETTINGS.setAttribute("application.hidenavigation", false);
        GUI.toggleNavigation();
      }
      Tree alt = navigation();
      eigene = new Tree(alt.getParent(), SWT.FULL_SELECTION);
      eigene.setLayoutData(new GridData(GridData.FILL_BOTH));
      eigene.addListener(SWT.Selection, e -> {
        if (e.item != null && e.item.getData() instanceof Action)
          starten((Action) e.item.getData());
      });
      fuellen();
      zeigen(alt, false);
      EINSTELLUNGEN.setAttribute(AKTIV, true);
    }
    catch (Exception | LinkageError e)
    {
      Logger.error("Haushalt: Navigation der WISO-Ansicht nicht moeglich", e);
      if (aktiv())
        eigene.dispose();
      eigene = null;
    }
  }

  public static void aus()
  {
    EINSTELLUNGEN.setAttribute(AKTIV, false);
    if (!aktiv())
      return;
    Tree weg = eigene;
    eigene = null;
    try
    {
      zeigen(navigation(), true);
    }
    catch (Exception e)
    {
      Logger.error("Haushalt: Navigation von Jameica nicht gefunden", e);
    }
    // Der Klick kommt aus diesem Baum, deshalb erst danach entfernen
    GUI.getDisplay().asyncExec(() -> {
      Composite c = weg.isDisposed() ? null : weg.getParent();
      weg.dispose();
      if (c != null)
        c.layout();
    });
    GUI.startView(de.willuhn.jameica.hbci.gui.views.KontoList.class, null);
  }

  public static void beimStart()
  {
    if (!EINSTELLUNGEN.getBoolean(AKTIV, false))
      return;
    // Hibiscus Einfach startet ebenfalls von selbst und hat dann Vorrang
    GUI.getDisplay().asyncExec(() -> GUI.getDisplay().timerExec(500, () -> {
      if (!Customizing.SETTINGS.getBoolean("application.hidenavigation", false))
        ein();
    }));
  }

  /** Jameica bietet keinen Zugriff auf den Baum. */
  private static Tree navigation() throws ReflectiveOperationException
  {
    Field f = Navigation.class.getDeclaredField("mainTree");
    f.setAccessible(true);
    return (Tree) f.get(GUI.getNavigation());
  }

  private static void zeigen(Tree t, boolean sichtbar)
  {
    t.setVisible(sichtbar);
    ((GridData) t.getLayoutData()).exclude = !sichtbar;
    t.getParent().layout();
  }

  /** Baut die Navigation neu auf, wenn Konten dazugekommen, umbenannt, umsortiert oder weg sind. */
  static void auffrischen() throws Exception
  {
    if (aktiv() && !konten().equals(konten))
      fuellen();
  }

  private static String konten() throws Exception
  {
    StringBuilder b = new StringBuilder();
    for (List<Konto> block : Startseite.bloecke().values())
      for (Konto k : block)
        b.append(k.getID()).append(' ').append(Startseite.name(k)).append('\n');
    return b.toString();
  }

  private static void fuellen() throws Exception
  {
    eigene.setRedraw(false);
    try
    {
      eigene.removeAll();
      konten = konten();
      eintrag(null, "Übersicht", x -> GUI.startView(Startseite.class, null));
      TreeItem b = eintrag(null, "Buchungen", x -> Buchungen.oeffnen(null));
      for (List<Konto> block : Startseite.bloecke().values())
        for (Konto k : block)
          eintrag(b, Startseite.name(k), x -> Buchungen.oeffnen(k));
      TreeItem z = eintrag(null, "Zahlungsverkehr", null);
      hibiscus(z, "Neue Überweisung", "AuslandsUeberweisungNew");
      hibiscus(z, "Überweisungen", "AuslandsUeberweisungList");
      hibiscus(z, "Daueraufträge", "SepaDauerauftragList");
      hibiscus(z, "Lastschriften", "SepaLastschriftList");
      hibiscus(z, "Adressen", "EmpfaengerList");
      TreeItem a = eintrag(null, "Auswerten und Planen", null);
      eintrag(a, "Ausgaben nach Kategorie", x -> GUI.startView(Kategorien.class, null));
      eintrag(a, "Budget", x -> GUI.startView(Budgets.class, null));
      eintrag(a, "Regelmäßige Zahlungen", x -> GUI.startView(PostenListe.class, null));
      hibiscus(a, "Einnahmen und Ausgaben", "EinnahmenAusgaben");
      hibiscus(a, "Kontosaldenverlauf (einzeln)", "SaldoChart");
      TreeItem h = eintrag(null, "Haushalt und Leben", null);
      eintrag(h, "Wohnnebenkosten (Zähler)", x -> GUI.startView(ZaehlerListe.class, null));
      eintrag(h, "Zählerstände erfassen", x -> GUI.startView(StaendeErfassen.class, null));
      TreeItem v = eintrag(null, "Verwaltung", null);
      hibiscus(v, "Kategorien", "UmsatzTypTree");
      eintrag(v, "Regeln", x -> GUI.startView(Regeln.class, null));
      eintrag(v, "Aufteilungen prüfen", x -> GUI.startView(Wiederholungen.class, null));
      hibiscus(v, "Kontoauszüge", "KontoauszugPdfList");
      hibiscus(v, "Konten verwalten", "KontoList");
      hibiscus(v, "Bank-Zugänge", "PassportList");
      eintrag(v, "PayPal-Zahlungen verknüpfen", x -> GUI.startView(Verknuepfen.class, null));
      eintrag(v, "Kartenabrechnungen zuordnen", x -> GUI.startView(Kartenabrechnungen.class, null));
      eintrag(v, "PayPal einrichten", x -> GUI.startView(PaypalEinrichten.class, null));
      eintrag(v, "Amazon Visa einrichten", x -> GUI.startView(KarteEinrichten.class, null));
      eintrag(v, "Umsätze aus WISO", x -> GUI.startView(WisoUmsaetze.class, null));
      eintrag(null, "Normale Ansicht", x -> aus());
      for (TreeItem i : eigene.getItems())
      {
        i.setFont(Font.BOLD.getSWTFont());
        i.setExpanded(true);
      }
    }
    finally
    {
      eigene.setRedraw(true);
    }
  }

  private static TreeItem eintrag(TreeItem oben, String name, Action a)
  {
    TreeItem i = oben == null ? new TreeItem(eigene, SWT.NONE) : new TreeItem(oben, SWT.NONE);
    i.setText(name);
    i.setData(a);
    return i;
  }

  private static void hibiscus(TreeItem oben, String name, String klasse)
  {
    eintrag(oben, name, x -> {
      try
      {
        ((Action) Class.forName(HIBISCUS + klasse).getDeclaredConstructor().newInstance()).handleAction(x);
      }
      catch (ReflectiveOperationException e)
      {
        throw new ApplicationException("Diesen Bereich gibt es in dieser Version von Hibiscus nicht.", e);
      }
    });
  }

  static void starten(Action a)
  {
    try
    {
      a.handleAction(null);
    }
    catch (ApplicationException e)
    {
      Application.getMessagingFactory().sendMessage(new StatusBarMessage(e.getMessage(), StatusBarMessage.TYPE_ERROR));
    }
  }
}
