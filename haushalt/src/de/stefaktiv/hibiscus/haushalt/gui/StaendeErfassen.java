/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.stefaktiv.hibiscus.haushalt.daten.Datenbank;
import de.stefaktiv.hibiscus.haushalt.daten.Stand;
import de.stefaktiv.hibiscus.haushalt.daten.Zaehler;
import de.stefaktiv.hibiscus.haushalt.rechnung.Verbrauch;
import de.willuhn.jameica.gui.AbstractView;
import de.willuhn.jameica.gui.GUI;
import de.willuhn.jameica.gui.input.DateInput;
import de.willuhn.jameica.gui.input.DecimalInput;
import de.willuhn.jameica.gui.parts.ButtonArea;
import de.willuhn.jameica.gui.util.SimpleContainer;
import de.willuhn.util.ApplicationException;

/** Alle Zaehler auf einmal erfassen, z.B. beim monatlichen Rundgang. */
public class StaendeErfassen extends AbstractView
{
  private DateInput datum;
  private final Map<Zaehler, DecimalInput> felder = new LinkedHashMap<>();

  @Override
  public void bind() throws Exception
  {
    GUI.getView().setTitle("Zählerstände erfassen");
    SimpleContainer c = new SimpleContainer(getParent());
    felder.clear();
    for (Zaehler z : Datenbank.zaehler())
      if (z.aktiv)
        felder.put(z, null);

    if (felder.isEmpty())
    {
      c.addText("Es gibt noch keinen Zähler. Lege zuerst einen an.", true);
      ButtonArea b = new ButtonArea();
      b.addButton("Neuer Zähler", x -> GUI.startView(ZaehlerDetail.class, new Zaehler()), null, true, "document-new.png");
      b.paint(getParent());
      return;
    }

    c.addText("Trage die abgelesenen Stände ein. Leere Felder werden übersprungen. "
        + "Einen Zählertausch trägst du direkt beim Zähler ein.", true);
    datum = new DateInput(new Date());
    datum.setName("Abgelesen am");
    c.addInput(datum);
    c.addHeadline("Zählerstände");
    for (Zaehler z : felder.keySet())
    {
      List<Stand> l = Datenbank.staende(z.id);
      DecimalInput i = new DecimalInput(Double.NaN, Hilfe.format("0.###"));
      i.setName(z.bezeichnung);
      Stand s = l.isEmpty() ? null : l.get(l.size() - 1);
      i.setComment(Hilfe.leer(z.einheit) + (s == null ? "" : "   zuletzt " + Hilfe.stand(s.stand) + " am " + s.datum.format(Hilfe.DATUM)));
      c.addInput(i);
      felder.put(z, i);
    }

    ButtonArea b = new ButtonArea();
    b.addButton("Speichern", x -> Hilfe.ausfuehren(this::speichern), null, true, "document-save.png");
    b.paint(getParent());
  }

  private void speichern() throws Exception
  {
    List<Stand> neu = new ArrayList<>();
    for (Map.Entry<Zaehler, DecimalInput> e : felder.entrySet())
    {
      Object wert = e.getValue().getValue();
      if (!(wert instanceof Number) || Double.isNaN(((Number) wert).doubleValue()))
        continue;
      Zaehler z = e.getKey();
      Stand s = new Stand(Hilfe.datum(datum), ((Number) wert).doubleValue(), false);
      s.zaehlerId = z.id;
      List<Stand> l = Datenbank.staende(z.id);
      String fehler = Verbrauch.pruefen(l, s);
      if (fehler != null)
        throw new ApplicationException(z.bezeichnung + ": " + fehler);
      if (Verbrauch.auffaellig(l, s) && !Hilfe.fragen(z.bezeichnung + ": Der Verbrauch wäre mehr als fünfmal so hoch wie bisher. Trotzdem speichern?"))
        return;
      neu.add(s);
    }
    if (neu.isEmpty())
      throw new ApplicationException("Bitte mindestens einen Zählerstand eingeben.");
    Datenbank.speichern(neu);
    Hilfe.meldung(neu.size() == 1 ? "Zählerstand gespeichert" : neu.size() + " Zählerstände gespeichert");
    GUI.startView(ZaehlerListe.class, null);
  }
}
