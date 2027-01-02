/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.gui;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

import de.stefaktiv.hibiscus.haushalt.rechnung.Verlauf;

/** Zeichnet den Kontostand ueber die Zeit als Treppenlinie. Unter der Maus stehen Tag und Stand. */
class SaldoBild extends Canvas
{
  private final LocalDate von;
  private final long[] cent;
  private final List<Long> achse;
  private final Color linie;
  private final Color raster;
  private final Color schrift;
  private Rectangle feld = new Rectangle(0, 0, 1, 1);
  private int tag = -1;

  SaldoBild(Composite c, LocalDate von, long[] cent)
  {
    super(c, SWT.DOUBLE_BUFFERED);
    this.von = von;
    this.cent = cent;
    long min = Long.MAX_VALUE;
    long max = Long.MIN_VALUE;
    for (long l : cent)
    {
      min = Math.min(min, l);
      max = Math.max(max, l);
    }
    achse = Verlauf.achse(min, max, 5);
    setBackground(getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
    linie = new Color(getDisplay(), new RGB(42, 120, 214));
    raster = getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND);
    schrift = getDisplay().getSystemColor(SWT.COLOR_LIST_FOREGROUND);
    addListener(SWT.Dispose, e -> linie.dispose());
    addListener(SWT.Paint, e -> malen(e.gc));
    addListener(SWT.MouseMove, e -> zeigen(feld.contains(e.x, e.y) ? Math.min(cent.length - 1, (e.x - feld.x) * cent.length / feld.width) : -1));
    addListener(SWT.MouseExit, e -> zeigen(-1));
  }

  private void zeigen(int t)
  {
    if (t == tag)
      return;
    tag = t;
    redraw();
  }

  private int x(int t)
  {
    return feld.x + (int) ((long) t * feld.width / cent.length);
  }

  private int y(long wert)
  {
    long unten = achse.get(0);
    long oben = achse.get(achse.size() - 1);
    return feld.y + feld.height - (int) Math.round((wert - unten) * (double) feld.height / (oben - unten));
  }

  private static String euro(long c)
  {
    return Hilfe.format("#,##0").format(c / 100.0) + " €";
  }

  private void malen(GC g)
  {
    Rectangle r = getClientArea();
    int zeile = g.getFontMetrics().getHeight();
    int links = 0;
    for (Long l : achse)
      links = Math.max(links, g.textExtent(euro(l)).x);
    feld = new Rectangle(links + 10, zeile + 6, Math.max(1, r.width - links - 20), Math.max(1, r.height - 2 * zeile - 16));

    g.setForeground(schrift);
    for (Long l : achse)
    {
      g.setForeground(raster);
      g.drawLine(feld.x, y(l), feld.x + feld.width, y(l));
      g.setForeground(schrift);
      Point p = g.textExtent(euro(l));
      g.drawText(euro(l), feld.x - 6 - p.x, y(l) - p.y / 2, true);
    }
    daten(g);

    int[] p = new int[cent.length * 4];
    for (int i = 0; i < cent.length; i++)
    {
      p[4 * i] = x(i);
      p[4 * i + 2] = x(i + 1);
      p[4 * i + 1] = y(cent[i]);
      p[4 * i + 3] = p[4 * i + 1];
    }
    int[] flaeche = new int[p.length + 4];
    System.arraycopy(p, 0, flaeche, 2, p.length);
    flaeche[0] = feld.x;
    flaeche[1] = y(0);
    flaeche[p.length + 2] = p[p.length - 2];
    flaeche[p.length + 3] = y(0);
    g.setAntialias(SWT.ON);
    g.setBackground(linie);
    g.setAlpha(45);
    g.fillPolygon(flaeche);
    g.setAlpha(255);
    g.setForeground(linie);
    g.setLineWidth(2);
    g.drawPolyline(p);
    g.setLineWidth(1);

    if (tag < 0)
      return;
    int x = (x(tag) + x(tag + 1)) / 2;
    g.setForeground(schrift);
    g.setAlpha(110);
    g.drawLine(x, feld.y, x, feld.y + feld.height);
    g.setAlpha(255);
    g.fillOval(x - 4, y(cent[tag]) - 4, 9, 9);
    String s = Hilfe.DATUM.format(von.plusDays(tag)) + ":  " + Hilfe.euro(cent[tag] / 100.0);
    int breit = g.textExtent(s).x;
    g.drawText(s, Math.max(feld.x, Math.min(x - breit / 2, feld.x + feld.width - breit)), 2, true);
  }

  /** Beschriftet Monats- oder Jahresanfaenge, kurze Zeitraeume nach Tagen. So viele, wie nebeneinander passen. */
  private void daten(GC g)
  {
    boolean jahre = cent.length > 1100;
    boolean kurz = cent.length < 70;
    DateTimeFormatter f = jahre ? DateTimeFormatter.ofPattern("uuuu") : Hilfe.DATUM;
    int platz = g.textExtent(f.format(von)).x + 24;
    LocalDate bis = von.plusDays(cent.length);
    LocalDate d = kurz ? von : von.getDayOfMonth() == 1 ? von : von.withDayOfMonth(1).plusMonths(1);
    if (jahre && d.getDayOfYear() != 1)
      d = d.withDayOfYear(1).plusYears(1);
    int frei = 0;
    for (; d.isBefore(bis); d = kurz ? d.plusDays(1) : jahre ? d.plusYears(1) : d.plusMonths(1))
    {
      int x = x((int) ChronoUnit.DAYS.between(von, d));
      int halb = platz / 2 - 12;
      if (x - halb < frei || x + halb > feld.x + feld.width + 8)
        continue;
      g.setForeground(schrift);
      g.drawLine(x, feld.y + feld.height, x, feld.y + feld.height + 4);
      g.drawText(f.format(d), x - halb, feld.y + feld.height + 6, true);
      frei = x + halb + 24;
    }
  }
}
