/* Hibiscus Haushalt - Copyright (c) 2026 stefaktiv - GPL-2.0-or-later */
package de.stefaktiv.hibiscus.haushalt.rechnung;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import de.willuhn.util.ApplicationException;

/**
 * Zerlegt die Spalte "Kategorie (lang)" von WISO. Dort trennt " - " die Ebenen, kommt aber auch in
 * Namen vor. Eindeutig wird es erst mit dem Kategorienbaum oder den Kategorien in Hibiscus.
 */
public final class Pfade
{
  private static final String TRENNER = " - ";
  private final Map<String, List<List<String>>> bekannt = new HashMap<>();
  /** Kategorien, die nicht eindeutig sind. */
  public final Set<String> unklar = new TreeSet<>();

  public Pfade(Collection<List<String>> pfade)
  {
    for (List<String> p : pfade)
    {
      List<List<String>> l = bekannt.computeIfAbsent(klein(String.join(TRENNER, p)), k -> new ArrayList<>());
      if (l.stream().noneMatch(x -> klein(String.join("\n", x)).equals(klein(String.join("\n", p)))))
        l.add(p);
    }
  }

  private static String klein(String s)
  {
    return s.toLowerCase(Locale.GERMAN);
  }

  /** Liest den Kategorienbaum (.Tre), den WISO exportiert: je Ebene ein Tabulator. */
  public static List<List<String>> baum(String text) throws ApplicationException
  {
    String[] z = text.split("\r?\n|\r");
    if (!z[0].trim().equals("Baumdaten"))
      throw new ApplicationException("Das ist kein Kategorienbaum aus WISO.");
    List<List<String>> l = new ArrayList<>();
    List<String> stapel = new ArrayList<>();
    int i = 1;
    while (i < z.length && z[i].startsWith("\t")) // Kopfzeilen
      ++i;
    for (; i < z.length; ++i)
    {
      if (z[i].isBlank())
        continue;
      int ebene = 0;
      while (z[i].charAt(ebene) == '\t')
        ++ebene;
      if (ebene > stapel.size())
        throw new ApplicationException("Der Kategorienbaum ist in Zeile " + (i + 1) + " nicht lesbar.");
      stapel = new ArrayList<>(stapel.subList(0, ebene));
      stapel.add(z[i].trim());
      l.add(stapel);
    }
    return l;
  }

  List<String> aufloesen(String name, String lang)
  {
    if (lang.isEmpty() || lang.equalsIgnoreCase("Keine"))
      return List.of();
    List<String> gefunden = null;
    int n = 0;
    for (List<String> p : bekannt.getOrDefault(klein(lang), List.of()))
      if (name.isEmpty() || p.get(p.size() - 1).equalsIgnoreCase(name))
      {
        gefunden = p;
        n++;
      }
    if (n == 1)
      return gefunden;
    if (n == 0 && !name.isEmpty())
    {
      if (lang.equalsIgnoreCase(name))
        return List.of(name);
      if (klein(lang).endsWith(klein(TRENNER + name)))
      {
        String oben = lang.substring(0, lang.length() - name.length() - TRENNER.length());
        List<List<String>> o = oben.contains(TRENNER) ? bekannt.getOrDefault(klein(oben), List.of()) : List.of(List.of(oben));
        if (o.size() == 1)
        {
          List<String> l = new ArrayList<>(o.get(0));
          l.add(name);
          return l;
        }
      }
    }
    unklar.add(lang);
    return List.of();
  }
}
