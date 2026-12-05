package juloo.keyboard2.suggestions;

import java.text.Normalizer;

/** Decide independently of candidate order whether Space can change a word. */
final class SpaceAutocorrect
{
  static final float MIN_TOUCH_PROXIMITY = .75f;
  static final float MIN_SCORE_LEAD = 7f;
  static final int MIN_FREQUENCY = 6;

  static String choose(boolean enabled, boolean atTypedWordEnd, String literal,
      SuggestionRanker.Result result)
  {
    if (!enabled || !atTypedWordEnd || result == null)
      return null;
    // The grammar rules already require an unambiguous single subject at
    // sentence start. Dictionary spelling corrections need strong touch evidence.
    if (result.grammar != null)
      return result.grammar;
    if (result.spelling.isEmpty() || literal.codePointCount(0, literal.length()) < 3
        || hasAccents(literal))
      return null;
    SuggestionRanker.Spelling best = result.spelling.get(0);
    if (best.needsConfirmation || best.touch < MIN_TOUCH_PROXIMITY || best.frequency < MIN_FREQUENCY)
      return null;
    if (result.spelling.size() > 1 && best.score - result.spelling.get(1).score < MIN_SCORE_LEAD)
      return null;
    return best.word;
  }

  private static boolean hasAccents(String word)
  {
    String decomposed = Normalizer.normalize(word, Normalizer.Form.NFD);
    for (int i = 0; i < decomposed.length();)
    {
      int c = decomposed.codePointAt(i);
      int type = Character.getType(c);
      if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
          || type == Character.ENCLOSING_MARK)
        return true;
      i += Character.charCount(c);
    }
    return false;
  }
}
