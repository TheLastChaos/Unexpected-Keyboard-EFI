package juloo.keyboard2;

import java.util.Locale;

/** Match regional keyboard and dictionary locales to a sentence pack language. */
final class SentenceLanguage
{
  private SentenceLanguage() {}

  static String resolve(String selectedDictionary, String subtypeTag, String fallback)
  {
    String dictionary = primaryLanguage(selectedDictionary);
    if (dictionary != null)
      return dictionary;
    String subtype = primaryLanguage(subtypeTag);
    return subtype != null ? subtype : primaryLanguage(fallback);
  }

  static String primaryLanguage(String tag)
  {
    if (tag == null || tag.equalsIgnoreCase("unknown"))
      return null;
    String language = Locale.forLanguageTag(tag.replace('_', '-')).getLanguage();
    return language.isEmpty() ? null : language;
  }
}
