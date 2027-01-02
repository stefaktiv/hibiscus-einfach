/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import de.stefaktiv.hibiscus.haushalt.daten.Buchung;
import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Regel;
import de.stefaktiv.hibiscus.haushalt.daten.Splitkategorie;
import de.stefaktiv.hibiscus.haushalt.daten.Teil;
import de.stefaktiv.hibiscus.haushalt.daten.Verknuepfungen;
import de.stefaktiv.hibiscus.haushalt.rechnung.Regelwerk;
import de.willuhn.jameica.hbci.messaging.ImportMessage;
import de.willuhn.jameica.hbci.messaging.ObjectChangedMessage;
import de.willuhn.jameica.hbci.messaging.ObjectMessage;
import de.willuhn.jameica.hbci.rmi.Umsatz;
import de.willuhn.jameica.messaging.Message;
import de.willuhn.jameica.messaging.MessageConsumer;
import de.willuhn.jameica.messaging.StatusBarMessage;
import de.willuhn.jameica.system.Application;
import de.willuhn.logging.Logger;
import de.willuhn.util.ApplicationException;

/** Wendet die Regeln nach jedem Abruf und beim Start an. Jameica meldet die Klasse selbst als Empfaenger an. */
public class Automatik implements MessageConsumer
{
  /** Ein Abruf bringt viele Umsaetze kurz hintereinander. Erst danach wird einmal gerechnet. */
  private static final int SEKUNDEN = 3;

  private static final ScheduledExecutorService ARBEITER = Executors.newSingleThreadScheduledExecutor(r -> {
    Thread t = new Thread(r, "haushalt-regeln");
    t.setDaemon(true);
    return t;
  });
  private static ScheduledFuture<?> geplant;

  @Override
  public Class<?>[] getExpectedMessageTypes()
  {
    return new Class[] { ImportMessage.class, ObjectChangedMessage.class };
  }

  @Override
  public boolean autoRegister()
  {
    return true;
  }

  @Override
  public void handleMessage(Message m)
  {
    if (!(((ObjectMessage) m).getObject() instanceof Umsatz))
      return;
    if (m instanceof ImportMessage)
      planen();
    else
      nachziehen();
  }

  private static ScheduledFuture<?> kategorien;

  /** Hat sich eine Kategorie geaendert, kann bei einer verknuepften Zahlung die andere Seite zaehlen. */
  public static synchronized void nachziehen()
  {
    if (kategorien != null)
      kategorien.cancel(false);
    kategorien = ARBEITER.schedule(Verknuepfungen::abgleichen, 1, TimeUnit.SECONDS);
  }

  static synchronized void planen()
  {
    if (geplant != null)
      geplant.cancel(false);
    geplant = ARBEITER.schedule(() -> {
      try
      {
        Regelwerk w = anwenden();
        int n = Verknuepfungen.nachAbruf();
        int k = Verknuepfungen.kartenNachAbruf();
        Verknuepfungen.abgleichen();
        String text = (w.aufteilen.isEmpty() ? "" : text(w) + ". ") + (n == 0 ? "" : n == 1 ? "1 PayPal-Zahlung verknüpft" : n + " PayPal-Zahlungen verknüpft")
            + (k == 0 ? "" : (n == 0 ? "" : ". ") + (k == 1 ? "1 Kartenabrechnung zugeordnet" : k + " Kartenabrechnungen zugeordnet"));
        if (!text.isEmpty())
          Application.getMessagingFactory().sendMessage(new StatusBarMessage(text.trim(), StatusBarMessage.TYPE_SUCCESS));
      }
      catch (Exception e)
      {
        Logger.error("Haushalt: Regeln konnten nicht angewendet werden", e);
      }
    }, SEKUNDEN, TimeUnit.SECONDS);
  }

  /** Meldung fuer den Benutzer. */
  public static String text(Regelwerk w)
  {
    int n = w.aufteilen.size();
    int p = w.pruefen.size();
    return (n == 1 ? "1 Umsatz" : n + " Umsätze") + " nach Regel aufgeteilt"
        + (p == 0 ? "" : ", " + p + " zu prüfen (Haushalt > Aufteilungen prüfen)");
  }

  /** Teilt alle passenden Umsaetze auf und liefert das Ergebnis. */
  public static synchronized Regelwerk anwenden() throws ApplicationException
  {
    Regelwerk w = pruefen(Datenbank.regeln());
    if (!w.aufteilen.isEmpty())
    {
      Map<Integer, List<Teil>> m = new HashMap<>();
      w.aufteilen.forEach((b, t) -> m.put(b.id, t));
      Datenbank.aufteilen(m);
      Logger.info("Haushalt: " + m.size() + " Umsaetze nach Regel aufgeteilt");
    }
    Splitkategorie.abgleichen();
    return w;
  }

  /** Was die Regeln tun wuerden, ohne etwas zu aendern. */
  public static Regelwerk pruefen(List<Regel> regeln) throws ApplicationException
  {
    LocalDate ab = regeln.stream().filter(r -> r.aktiv).map(r -> r.ab).min(LocalDate::compareTo).orElse(null);
    if (ab == null)
      return new Regelwerk(List.of(), List.of(), Set.of());
    Set<Integer> gesperrt = new HashSet<>(Datenbank.teile().keySet());
    gesperrt.addAll(Datenbank.ungeteilt());
    List<Buchung> l = Datenbank.buchungen(ab);
    return new Regelwerk(regeln, l, gesperrt);
  }
}
