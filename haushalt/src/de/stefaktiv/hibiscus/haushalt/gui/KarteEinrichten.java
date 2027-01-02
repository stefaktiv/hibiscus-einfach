/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.custom.BusyIndicator;

import de.stefaktiv.hibiscus.haushalt.karte.Karte;
import de.stefaktiv.hibiscus.haushalt.karte.KartenBackend;
import de.stefaktiv.hibiscus.haushalt.karte.KartenKontoauszug;
import de.stefaktiv.hibiscus.haushalt.karte.Kartenzugang;
import de.stefaktiv.hibiscus.haushalt.karte.Sitzung;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.CheckboxInput;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.LabelInput;
import de.willuhn.jameica.gui.input.PasswordInput;
import de.willuhn.jameica.gui.input.SelectInput;
import de.willuhn.jameica.gui.input.TextInput;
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

/** Legt ein Konto fuer die Amazon Visa an oder aendert den Zugang dazu. */
public class KarteEinrichten extends AbstractView
{
  private static final String BLZ = "50034200";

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

  private Konto bisher;
  private SelectInput konto;
  private TextInput name;
  private TextInput inhaber;
  private DateInput beginn;
  private TextInput email;
  private PasswordInput pin;
  private CheckboxInput merken;
  private SelectInput karte;
  private LabelInput ergebnis;

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Amazon Visa einrichten");
    Konto k = getCurrentObject() instanceof Konto ? (Konto) getCurrentObject() : null;
    List<Konto> da = Kartenzugang.konten();
    if (k == null && !(getCurrentObject() instanceof String) && !da.isEmpty())
      k = da.get(0);
    bisher = k;
    boolean eingerichtet = Kartenzugang.zustaendig(k);

    LabelGroup g = new LabelGroup(getParent(), "Zugang bei Openbank Pay (früher Zinia)");
    g.addText("Trage E-Mail-Adresse und PIN ein, mit denen du dich bei Openbank Pay anmeldest, und wähle „Anmelden und Karten suchen“. "
        + "Das Plugin liest nur, es kann nichts überweisen.", true);
    email = new TextInput(eingerichtet ? k.getKundennummer() : null);
    g.addLabelPair("E-Mail-Adresse", email);
    String gespeichert = eingerichtet ? Kartenzugang.pin(k) : null;
    pin = new PasswordInput(gespeichert);
    pin.setComment("4 Ziffern");
    g.addLabelPair("PIN", pin);
    merken = new CheckboxInput(gespeichert != null);
    merken.setName("PIN verschlüsselt auf diesem Rechner speichern, sonst fragt das Plugin bei jedem Abruf danach");
    g.addInput(merken);
    String ziffern = eingerichtet ? Kartenzugang.endziffern(k) : null;
    karte = new SelectInput(ziffern == null ? List.of() : List.of(ziffern), ziffern);
    karte.setPleaseChoose("noch keine gefunden");
    karte.setComment("Die letzten 4 Ziffern");
    g.addLabelPair("Karte", karte);
    ergebnis = new LabelInput("noch nicht getestet");
    g.addLabelPair("Verbindung", ergebnis);

    g = new LabelGroup(getParent(), "Konto");
    List<Wahl> wahl = new ArrayList<>();
    wahl.add(new Wahl(null, "Neues Konto anlegen"));
    Wahl vorher = wahl.get(0);
    for (Konto x : KontoUtil.getKonten(KontoFilter.ACTIVE))
    {
      // Auch ein Offline-Konto oder eines, das bisher ein anderes Plugin abgerufen hat, laesst sich umstellen
      if (!Kartenzugang.zustaendig(x) && !x.hasFlag(Konto.FLAG_OFFLINE) && !BLZ.equals(x.getBLZ()))
        continue;
      Wahl w = new Wahl(x, Startseite.name(x));
      wahl.add(w);
      if (k != null && k.getID().equals(x.getID()))
        vorher = w;
    }
    konto = new SelectInput(wahl, vorher);
    konto.addListener(e -> gewechselt());
    g.addLabelPair("Konto in Hibiscus", konto);
    name = new TextInput(k == null ? "Amazon Visa" : k.getBezeichnung(), 255);
    g.addLabelPair("Bezeichnung", name);
    inhaber = new TextInput(k == null ? inhaber() : k.getName(), HBCIProperties.HBCI_TRANSFER_NAME_MAXLENGTH);
    g.addLabelPair("Kontoinhaber", inhaber);
    beginn = new DateInput(Hilfe.date(k == null ? KartenKontoauszug.vorschlag() : KartenKontoauszug.beginn(k)));
    beginn.setComment("Älter als 90 Tage nur mit Code per SMS");
    g.addLabelPair("Umsätze ab", beginn);

    ButtonArea b = new ButtonArea();
    b.addButton("Anmelden und Karten suchen", x -> Hilfe.ausfuehren(this::suchen), null, false, "view-refresh.png");
    if (eingerichtet)
    {
      Konto alt = k;
      b.addButton("Umsätze abrufen", x -> new KontoFetchUmsaetze().handleAction(alt), null, false, "mail-send-receive.png");
    }
    b.addButton("Speichern", x -> Hilfe.ausfuehren(this::speichern), null, true, "document-save.png");
    b.paint(getParent());
  }

  private static String inhaber() throws Exception
  {
    List<Konto> l = KontoUtil.getKonten(KontoFilter.ACTIVE);
    return l.isEmpty() ? null : l.get(0).getName();
  }

  /** Nur die Felder zum Konto wechseln. E-Mail-Adresse, PIN und gefundene Karte bleiben stehen. */
  private void gewechselt()
  {
    try
    {
      Konto x = ((Wahl) konto.getValue()).konto;
      if (bisher == null ? x == null : x != null && bisher.getID().equals(x.getID()))
        return;
      bisher = x;
      name.setValue(x == null ? "Amazon Visa" : x.getBezeichnung());
      inhaber.setValue(x == null ? inhaber() : x.getName());
      beginn.setValue(Hilfe.date(x == null ? KartenKontoauszug.vorschlag() : KartenKontoauszug.beginn(x)));
    }
    catch (Exception e)
    {
      Hilfe.meldung("Das Konto ist nicht lesbar: " + e.getMessage());
    }
  }

  private void suchen() throws Exception
  {
    String adresse = Hilfe.text(email);
    String ziffern = Hilfe.text(pin);
    List<Karte> karten = new ArrayList<>();
    Exception[] fehler = new Exception[1];
    BusyIndicator.showWhile(GUI.getDisplay(), () -> {
      try (Sitzung s = new Sitzung(adresse, ziffern, Kartenzugang::code))
      {
        karten.addAll(s.karten());
      }
      catch (Exception e)
      {
        fehler[0] = e;
      }
    });
    if (fehler[0] == null && karten.isEmpty())
      fehler[0] = new ApplicationException("In diesem Zugang gibt es keine Karte.");
    if (fehler[0] != null)
    {
      // In der Statuszeile waere der Text zu lang und bald wieder weg
      ergebnis.setColor(Color.ERROR);
      ergebnis.setValue(fehler[0].getMessage());
      throw fehler[0];
    }
    Object vorher = karte.getValue();
    List<String> l = karten.stream().map(x -> x.endziffern).toList();
    karte.setList(l);
    karte.setValue(l.contains(vorher) ? vorher : l.get(0));
    ergebnis.setColor(Color.SUCCESS);
    StringBuilder text = new StringBuilder("klappt. Stand: ");
    for (int i = 0; i < karten.size(); i++)
      text.append(i == 0 ? "" : ", ").append(Hilfe.euro(karten.get(i).stand / 100.0)).append(" (").append(karten.get(i).endziffern).append(")");
    ergebnis.setValue(text.toString());
  }

  private void speichern() throws Exception
  {
    String adresse = Hilfe.text(email);
    String geheim = Hilfe.text(pin);
    String ziffern = (String) karte.getValue();
    LocalDate ab = Hilfe.datum(beginn);
    if (adresse == null || !adresse.contains("@"))
      throw new ApplicationException("Bitte die E-Mail-Adresse eingeben.");
    if (ziffern == null)
      throw new ApplicationException("Bitte zuerst „Anmelden und Karten suchen“ wählen.");
    boolean speichern = Boolean.TRUE.equals(merken.getValue());
    if (speichern && (geheim == null || !geheim.matches("\\d{4}")))
      throw new ApplicationException("Bitte die 4-stellige PIN eingeben oder das Häkchen zum Speichern entfernen.");
    if (ab.isAfter(LocalDate.now()))
      throw new ApplicationException("„Umsätze ab“ darf nicht in der Zukunft liegen.");
    if (Hilfe.text(name) == null)
      throw new ApplicationException("Bitte eine Bezeichnung eingeben.");
    Konto k = ((Wahl) konto.getValue()).konto;
    boolean neu = k == null;
    if (neu)
    {
      k = (Konto) Settings.getDBService().createObject(Konto.class, null);
      // Hibiscus verlangt beide Nummern
      k.setKontonummer(ziffern);
      k.setBLZ(BLZ);
      k.setWaehrung("EUR");
    }
    else if (k.hasFlag(Konto.FLAG_OFFLINE))
      k.setFlags(k.getFlags() & ~Konto.FLAG_OFFLINE);
    k.setKundennummer(adresse);
    k.setBezeichnung(Hilfe.text(name));
    k.setName(Hilfe.text(inhaber));
    k.setBackendClass(KartenBackend.class.getName());
    k.store();
    Kartenzugang.pin(k, speichern ? geheim : null);
    Kartenzugang.endziffern(k, ziffern);
    KartenKontoauszug.beginn(k, ab);
    WisoAnsicht.auffrischen();
    Hilfe.meldung(neu ? "Das Konto „" + k.getBezeichnung() + "“ ist angelegt. Jetzt kannst du die Umsätze abrufen." : "Gespeichert");
    GUI.startView(KarteEinrichten.class, k);
  }
}
