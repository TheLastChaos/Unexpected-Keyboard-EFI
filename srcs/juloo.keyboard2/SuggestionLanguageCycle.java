package juloo.keyboard2;

import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** A stable order of suggestion languages, with one dictionary choice per language. */
final class SuggestionLanguageCycle
{
  private SuggestionLanguageCycle() {}

  static NavigableMap<String, String> choices(Set<String> installedDictionaries,
      Iterable<String> languages, String preferredDictionary)
  {
    NavigableMap<String, String> choices = new TreeMap<>();
    for (String dictionary : new TreeSet<>(installedDictionaries))
    {
      String language = SentenceLanguage.primaryLanguage(dictionary);
      if (language != null &&
          (dictionary.equals(preferredDictionary) || !choices.containsKey(language)))
        choices.put(language, dictionary);
    }
    for (String tag : languages)
    {
      String language = SentenceLanguage.primaryLanguage(tag);
      if (language != null && !choices.containsKey(language))
        choices.put(language, language);
    }
    return choices;
  }

  static String next(NavigableMap<String, String> choices, String current, boolean forward)
  {
    if (choices.size() < 2)
      return null;
    String next = null;
    if (current != null)
      next = forward ? choices.higherKey(current) : choices.lowerKey(current);
    if (next == null)
      next = forward ? choices.firstKey() : choices.lastKey();
    return choices.get(next);
  }
}
