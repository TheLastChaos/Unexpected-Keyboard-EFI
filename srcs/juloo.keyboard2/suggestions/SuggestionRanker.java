package juloo.keyboard2.suggestions;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import juloo.keyboard2.ComposeKey;
import juloo.keyboard2.ComposeKeyData;
import juloo.keyboard2.WordTouchEvidence;

/** Ranks candidates for a single word. The caller decides which word to target
    and whether to apply any candidate automatically. */
final class SuggestionRanker
{
  static final int MIN_COMPLETION_LETTERS = 6;
  static final int MIN_COMPLETION_SAVING = 3;
  static final int MAX_DICTIONARY_QUERY_LENGTH = 64;
  private static final int MAX_TOUCH_LOOKUPS = 16;
  private static final float MIN_LOOKUP_PROXIMITY = .35f;

  interface Dictionary
  {
    Entry find(String query);
    List<Entry> nearby(String query);
    List<Entry> completions(String query);
  }

  static final class Entry
  {
    final String word;
    final int frequency;

    Entry(String word, int frequency)
    {
      this.word = word;
      this.frequency = frequency;
    }
  }

  static final class Spelling
  {
    final String word;
    final int frequency;
    final float touch;
    final float score;
    final boolean needsConfirmation;

    Spelling(String word, int frequency, float touch, int sourceBonus)
    {
      this(word, frequency, touch, sourceBonus, false);
    }

    Spelling(String word, int frequency, float touch, int sourceBonus, boolean needsConfirmation)
    {
      this.needsConfirmation = needsConfirmation;
      this.word = word;
      this.frequency = frequency;
      this.touch = touch;
      score = frequency + 24f * touch + sourceBonus;
    }
  }

  static final class Result
  {
    final String[] choices;
    final String grammar;
    final List<Spelling> spelling;

    Result(String[] choices, String grammar, List<Spelling> spelling)
    {
      this.choices = choices;
      this.grammar = grammar;
      this.spelling = spelling;
    }
  }

  static Result rank(String literal, String sentenceBefore, boolean canComplete,
      Dictionary dictionary, WordTouchEvidence touches, String undoWord)
  {
    String query = normalize(literal);
    String grammar = GrammarCorrections.suggest(literal, sentenceBefore);
    Map<String, Spelling> scored = new LinkedHashMap<>();
    Set<String> completions = new LinkedHashSet<>();
    if (dictionary != null && !query.isEmpty() && query.length() <= MAX_DICTIONARY_QUERY_LENGTH)
    {
      // The trie may return an accent-stripped alias as a match. Only a
      // canonical match with the queried text establishes the exact spelling.
      Entry exact = dictionary.find(query);
      if (exact == null || !normalize(exact.word).equals(query))
      {
        if (exact != null && accentFold(exact.word).equals(accentFold(query)))
          addSpelling(scored, exact, literal, touches, 8);
        String folded = accentFold(query);
        if (!folded.equals(query))
        {
          Entry alternative = dictionary.find(folded);
          if (alternative != null && accentFold(alternative.word).equals(folded))
            addSpelling(scored, alternative, literal, touches, 8);
        }

        if (letterCount(query) >= 2)
        {
          for (Entry entry : dictionary.nearby(query))
            addNearbySpelling(scored, entry, literal, query, folded, touches);
          if (!folded.equals(query))
            for (Entry entry : dictionary.nearby(folded))
              addNearbySpelling(scored, entry, literal, query, folded, touches);
          addTouchSpelling(scored, dictionary, literal, query, folded, touches);

          for (int i = 1; i < query.length(); i++)
          {
            char a = query.charAt(i - 1), b = query.charAt(i);
            if (a == b || Character.isSurrogate(a) || Character.isSurrogate(b))
              continue;
            String transposed = query.substring(0, i - 1) + b + a + query.substring(i + 1);
            Entry entry = dictionary.find(transposed);
            if (entry != null && normalize(entry.word).equals(transposed))
              addSpelling(scored, entry, literal, touches, 3);
          }
        }
      }

      int typedLetters = letterCount(query);
      if (canComplete && typedLetters >= MIN_COMPLETION_LETTERS)
        for (Entry entry : dictionary.completions(query))
        {
          String proposed = normalize(entry.word);
          if (proposed.startsWith(query)
              && letterCount(proposed) - typedLetters >= MIN_COMPLETION_SAVING
              && isSingleWord(entry.word))
            completions.add(matchCase(entry.word, literal));
        }
    }

    List<Spelling> spelling = new ArrayList<>(scored.values());
    java.util.Collections.sort(spelling, (left, right) -> Float.compare(right.score, left.score));

    // Reserve room for the literal even when there are several corrections.
    Set<String> alternatives = new LinkedHashSet<>();
    addAlternative(alternatives, undoWord, literal);
    addAlternative(alternatives, grammar, literal);
    for (Spelling candidate : spelling)
      addAlternative(alternatives, candidate.word, literal);
    for (String completion : completions)
      addAlternative(alternatives, completion, literal);

    List<String> choices = new ArrayList<>();
    if (!literal.isEmpty())
    {
      for (String alternative : alternatives)
      {
        choices.add(alternative);
        if (choices.size() == Suggestions.MAX_COUNT - 1)
          break;
      }
      choices.add(literal);
    }
    return new Result(choices.toArray(new String[0]), grammar, spelling);
  }

  private static void addTouchSpelling(Map<String, Spelling> scored, Dictionary dictionary,
      String literal, String query, String folded, WordTouchEvidence touches)
  {
    if (touches == null || literal.length() != query.length())
      return;

    List<TouchReplacement> replacements = new ArrayList<>();
    for (int i = 0; i < query.length(); i++)
    {
      for (Map.Entry<Character, Float> neighbor : touches.nearbyLettersAt(i, literal.charAt(i)).entrySet())
      {
        char letter = neighbor.getKey();
        float proximity = neighbor.getValue();
        if (letter != query.charAt(i) && proximity >= MIN_LOOKUP_PROXIMITY)
          replacements.add(new TouchReplacement(i, letter, proximity));
      }
    }
    java.util.Collections.sort(replacements, (left, right) -> Float.compare(right.proximity, left.proximity));
    for (int i = 0; i < Math.min(replacements.size(), MAX_TOUCH_LOOKUPS); i++)
    {
      TouchReplacement replacement = replacements.get(i);
      int index = replacement.index;
      String probe = query.substring(0, index) + replacement.letter + query.substring(index + 1);
      Entry entry = dictionary.find(probe);
      if (entry != null && accentFold(probe).equals(accentFold(entry.word)))
        addNearbySpelling(scored, entry, literal, query, folded, touches);
    }
  }

  private static final class TouchReplacement
  {
    final int index;
    final char letter;
    final float proximity;

    TouchReplacement(int index, char letter, float proximity)
    {
      this.index = index;
      this.letter = letter;
      this.proximity = proximity;
    }
  }

  private static void addNearbySpelling(Map<String, Spelling> scored, Entry entry,
      String literal, String query, String folded, WordTouchEvidence touches)
  {
    String alternative = normalize(entry.word);
    if (!alternative.startsWith(query) && isSingleEdit(query, alternative))
    {
      addSpelling(scored, entry, literal, touches, 0);
      return;
    }

    // An unaccented dictionary alias can be one edit away even when the
    // canonical spelling needs both a different key and missing diacritics.
    String foldedAlternative = accentFold(alternative);
    if (query.length() != folded.length() || query.length() != alternative.length()
        || query.length() != foldedAlternative.length())
      return;
    int changedIndex = -1;
    for (int i = 0; i < query.length(); i++)
    {
      if (query.charAt(i) != folded.charAt(i) && query.charAt(i) != alternative.charAt(i))
        return; // Keep explicitly entered accents during the wider search.
      if (folded.charAt(i) != foldedAlternative.charAt(i))
      {
        if (changedIndex != -1)
          return;
        changedIndex = i;
      }
    }
    if (changedIndex == -1)
      return;
    float proximity = 0f;
    if (touches != null && literal.length() == query.length())
    {
      char source = literal.charAt(changedIndex);
      proximity = Math.max(touches.proximityAt(changedIndex, source, alternative.charAt(changedIndex)),
          touches.proximityAt(changedIndex, source, foldedAlternative.charAt(changedIndex)));
    }
    addSpelling(scored, entry, literal, proximity, -3, true);
  }

  private static void addSpelling(Map<String, Spelling> scored, Entry entry,
      String literal, WordTouchEvidence touches, int sourceBonus)
  {
    String candidate = matchCase(entry.word, literal);
    float touch = touches == null ? 0f : touches.score(literal, candidate);
    addSpelling(scored, entry, literal, touch, sourceBonus, false);
  }

  private static void addSpelling(Map<String, Spelling> scored, Entry entry,
      String literal, float touch, int sourceBonus, boolean needsConfirmation)
  {
    if (!isSingleWord(entry.word))
      return;
    String candidate = matchCase(entry.word, literal);
    String key = normalize(candidate);
    if (key.equals(normalize(literal)))
      return;
    Spelling value = new Spelling(candidate, entry.frequency, touch, sourceBonus, needsConfirmation);
    Spelling existing = scored.get(key);
    if (existing == null || value.score > existing.score)
      scored.put(key, value);
  }

  private static void addAlternative(Set<String> alternatives, String candidate, String literal)
  {
    if (candidate == null || normalize(candidate).equals(normalize(literal)))
      return;
    for (String alternative : alternatives)
      if (normalize(candidate).equals(normalize(alternative)))
        return;
    alternatives.add(candidate);
  }

  private static boolean isSingleWord(String text)
  {
    if (text.isEmpty())
      return false;
    for (int i = 0; i < text.length(); i++)
      if (Character.isWhitespace(text.charAt(i)) || Character.isSpaceChar(text.charAt(i)))
        return false;
    return true;
  }

  static String normalize(String word)
  {
    return Normalizer.normalize(word.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
  }

  /** Match the substitutions used to construct the dictionary's aliases. */
  static String accentFold(String word)
  {
    String normalized = normalize(word);
    StringBuilder folded = new StringBuilder(normalized.length());
    for (int i = 0; i < normalized.length(); i++)
    {
      char c = normalized.charAt(i);
      char replacement = ComposeKey.transform_char(ComposeKeyData.substitutions, c);
      folded.append(replacement == 0 ? c : replacement);
    }
    return folded.toString();
  }

  static String matchCase(String word, String literal)
  {
    if (literal.isEmpty() || word.isEmpty())
      return word;
    if (literal.equals(literal.toUpperCase(Locale.ROOT))
        && !literal.equals(literal.toLowerCase(Locale.ROOT)))
      return word.toUpperCase(Locale.ROOT);
    if (Character.isUpperCase(literal.codePointAt(0)))
    {
      int firstLength = Character.charCount(word.codePointAt(0));
      return word.substring(0, firstLength).toUpperCase(Locale.ROOT) + word.substring(firstLength);
    }
    return word;
  }

  private static int letterCount(String word)
  {
    int count = 0;
    for (int i = 0; i < word.length();)
    {
      int c = word.codePointAt(i);
      if (Character.isLetter(c))
        count++;
      i += Character.charCount(c);
    }
    return count;
  }

  /** The native distance search can treat an arbitrary suffix as one edit. */
  private static boolean isSingleEdit(String a, String b)
  {
    int i = 0;
    int aEnd = a.length(), bEnd = b.length();
    while (i < aEnd && i < bEnd)
    {
      int c = a.codePointAt(i);
      if (b.codePointAt(i) != c)
        break;
      i += Character.charCount(c);
    }
    while (i < aEnd && i < bEnd)
    {
      int c = a.codePointBefore(aEnd);
      if (b.codePointBefore(bEnd) != c)
        break;
      aEnd -= Character.charCount(c);
      bEnd -= Character.charCount(c);
    }
    return Math.max(a.codePointCount(i, aEnd), b.codePointCount(i, bEnd)) == 1;
  }
}
