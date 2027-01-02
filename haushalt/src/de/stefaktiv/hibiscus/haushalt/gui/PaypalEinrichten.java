/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.custom.BusyIndicator;

import de.stefaktiv.hibiscus.haushalt.paypal.Klient;
import de.stefaktiv.hibiscus.haushalt.paypal.PaypalBackend;
import de.stefaktiv.hibiscus.haushalt.paypal.PaypalKontoauszug;
import de.stefaktiv.hibiscus.haushalt.paypal.Zugang;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.LabelInput;
import de.willuhn.jameica.gui.input.PasswordInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.input.TextInput;
import de.willuhn.jameica.gui.internal.action.Program;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.Color;
import de.willuhn.jameica.gui.util.LabelGroup;
import de.willuhn.jameica.hbci.HBCIProperties;
import de.willuhn.jameica.hbci.Settings;
import de.willuhn.jameica.hbci.gui.action.KontoFetchUmsaetze;
import de.willuhn.jameica.hbci.gui.filter.KontoFilter;
import de.willuhn.jameica.hbci.rmi.Konto;
import de.willuhn.jameica.hbci.server.KontoUtil;
import de.willuhn.util.ApplicationException;

/** Legt ein Konto fuer PayPal an oder aendert seine Zugangsdaten. */
public class PaypalEinrichten extends AbstractView
{
  private static final String SEITE = "https://www.paypal.com/businessprofile/mytools/apiaccess/firstparty";

  /** Eintrag der Kontenauswahl. */
  private static class Wahl
  {
    final Konto konto;
    final String text;

    Wahl(Konto konto, String text)
    {
      this.konto = konto;
      this.text = text;
    }

    @Override
    public String toString()
    {
      return text;
    }
  }

  private SelectInput konto;
  private TextInput name;
  private TextInput inhaber;
  private DateInput beginn;
  private TextInput benutzer;
  private PasswordInput passwort;
  private PasswordInput signatur;
  private LabelInput ergebnis;

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("PayPal einrichten");
    Konto k = getCurrentObject() instanceof Konto ? (Konto) getCurrentObject() : null;
    List<Konto> da = Zugang.konten();
    if (k == null && !(getCurrentObject() instanceof String) && !da.isEmpty())
      k = da.get(0);
    Zugang z = k == null ? null : Zugang.lesen(k);

    LabelGroup g = new LabelGroup(getParent(), "So kommst du an die Zugangsdaten");
    g.addText("1. „PayPal-Seite öffnen“ anklicken und im Browser anmelden.\n"
        + "2. Als Partner einen Namen eingeben, zum Beispiel „Hibiscus“, und mit den veralteten Anmeldedaten weitermachen.\n"
        + "3. „API-Signatur“ wählen und zustimmen. PayPal zeigt dann Benutzername, Passwort und Signatur.\n"
        + "Gibt es schon eine Signatur, zum Beispiel für WISO, gelten deren drei Werte auch hier.", true);
    g.addText("PayPal führt diese Schnittstelle als veraltet. Ob sie für dein Konto freigeschaltet ist, zeigt „Verbindung testen“.", true);

    g = new LabelGroup(getParent(), "Konto");
    List<Wahl> wahl = new ArrayList<>();
    wahl.add(new Wahl(null, "Neues Konto anlegen"));
    Wahl vorher = wahl.get(0);
    for (Konto x : KontoUtil.getKonten(KontoFilter.ACTIVE))
    {
      // Auch ein Offline-Konto mit schon eingelesenen PayPal-Umsaetzen laesst sich umstellen
      if (!Zugang.zustaendig(x) && !x.hasFlag(Konto.FLAG_OFFLINE))
        continue;
      Wahl w = new Wahl(x, Startseite.name(x));
      wahl.add(w);
      if (k != null && k.getID().equals(x.getID()))
        vorher = w;
    }
    konto = new SelectInput(wahl, vorher);
    konto.addListener(e -> {
      Konto x = ((Wahl) konto.getValue()).konto;
      GUI.startView(PaypalEinrichten.class, x == null ? "neu" : x);
    });
    g.addLabelPair("Konto in Hibiscus", konto);
    name = new TextInput(k == null ? "PayPal" : k.getBezeichnung(), 255);
    g.addLabelPair("Bezeichnung", name);
    inhaber = new TextInput(k == null ? inhaber() : k.getName(), HBCIProperties.HBCI_TRANSFER_NAME_MAXLENGTH);
    g.addLabelPair("Kontoinhaber", inhaber);
    beginn = new DateInput(Hilfe.date(k == null ? LocalDate.now().minusYears(1) : PaypalKontoauszug.beginn(k)));
    beginn.setComment("Frühere Zahlungen holt das Plugin nicht.");
    g.addLabelPair("Umsätze ab", beginn);

    g = new LabelGroup(getParent(), "Zugangsdaten");
    benutzer = new TextInput(z == null ? null : z.benutzer);
    g.addLabelPair("API-Benutzername", benutzer);
    passwort = new PasswordInput(z == null ? null : z.passwort);
    g.addLabelPair("API-Passwort", passwort);
    signatur = new PasswordInput(z == null ? null : z.signatur);
    g.addLabelPair("Signatur", signatur);
    ergebnis = new LabelInput("noch nicht getestet");
    g.addLabelPair("Verbindung", ergebnis);
    g.addText("Jameica speichert die Werte verschlüsselt auf diesem Rechner. Sie stehen nicht in der Datenbank. Das Plugin liest bei PayPal nur, "
        + "es kann nichts überweisen.", true);

    ButtonArea b = new ButtonArea();
    b.addButton("PayPal-Seite öffnen", x -> new Program().handleAction(SEITE), null, false, "internet-web-browser.png");
    b.addButton("Verbindung testen", x -> Hilfe.ausfuehren(this::testen), null, false, "view-refresh.png");
    if (z != null)
    {
      Konto alt = k;
      b.addButton("Umsätze abrufen", x -> new KontoFetchUmsaetze().handleAction(alt), null, false, "mail-send-receive.png");
      b.addButton("Zugangsdaten löschen...", x -> Hilfe.ausfuehren(() -> {
        if (!Hilfe.fragen("Zugangsdaten löschen? Das Konto und seine Umsätze bleiben."))
          return;
        Zugang.loeschen(alt);
        GUI.startView(PaypalEinrichten.class, alt);
      }), null, false, "user-trash-full.png");
    }
    b.addButton("Speichern", x -> Hilfe.ausfuehren(this::speichern), null, true, "document-save.png");
    b.paint(getParent());
  }

  private static String inhaber() throws Exception
  {
    List<Konto> l = KontoUtil.getKonten(KontoFilter.ACTIVE);
    return l.isEmpty() ? null : l.get(0).getName();
  }

  private Zugang zugang() throws Exception
  {
    return new Zugang(Hilfe.text(benutzer), Hilfe.text(passwort), Hilfe.text(signatur));
  }

  private void testen() throws Exception
  {
    Klient k = new Klient(zugang());
    String[] text = new String[1];
    Exception[] fehler = new Exception[1];
    BusyIndicator.showWhile(GUI.getDisplay(), () -> {
      try
      {
        Long stand = k.stand("EUR");
        int n = k.suchen(Instant.now().minus(30, ChronoUnit.DAYS)).size();
        text[0] = "klappt. " + (stand == null ? "Den Stand nennt PayPal nicht" : "Stand: " + Hilfe.euro(stand / 100.0))
            + ", Einträge der letzten 30 Tage: " + n;
      }
      catch (Exception e)
      {
        fehler[0] = e;
      }
    });
    if (fehler[0] != null)
    {
      // In der Statuszeile waere der Text zu lang und bald wieder weg
      ergebnis.setColor(Color.ERROR);
      ergebnis.setValue(fehler[0].getMessage());
      throw fehler[0];
    }
    ergebnis.setColor(Color.SUCCESS);
    ergebnis.setValue(text[0]);
  }

  private void speichern() throws Exception
  {
    Zugang z = zugang();
    LocalDate ab = Hilfe.datum(beginn);
    if (ab.isAfter(LocalDate.now()))
      throw new ApplicationException("„Umsätze ab“ darf nicht in der Zukunft liegen.");
    if (Hilfe.text(name) == null)
      throw new ApplicationException("Bitte eine Bezeichnung eingeben.");
    Konto k = ((Wahl) konto.getValue()).konto;
    boolean neu = k == null;
    if (neu)
    {
      k = (Konto) Settings.getDBService().createObject(Konto.class, null);
      // Hibiscus verlangt Nummern. PayPal hat keine, deshalb eine aus dem Benutzernamen
      k.setKontonummer(String.format("%010d", Integer.toUnsignedLong(z.benutzer.hashCode())));
      k.setBLZ("00000000");
      k.setKundennummer(z.benutzer);
      k.setWaehrung("EUR");
    }
    else if (k.hasFlag(Konto.FLAG_OFFLINE))
      k.setFlags(k.getFlags() & ~Konto.FLAG_OFFLINE);
    k.setBezeichnung(Hilfe.text(name));
    k.setName(Hilfe.text(inhaber));
    k.setBackendClass(PaypalBackend.class.getName());
    k.store();
    z.speichern(k);
    PaypalKontoauszug.beginn(k, ab);
    WisoAnsicht.auffrischen();
    Hilfe.meldung(neu ? "Das Konto „" + k.getBezeichnung() + "“ ist angelegt. Jetzt kannst du die Umsätze abrufen." : "Gespeichert");
    GUI.startView(PaypalEinrichten.class, k);
  }
}
