package juloo.keyboard2;

import java.util.Map;

/** An expansion of a whole shortcut and the text needed to undo just that expansion. */
final class TextReplacementEdit
{
  final String shortcut;
  final String inserted;
  final String restored;
  final String separator;
  final int cursor;

  private TextReplacementEdit(WordTarget target, TextReplacements.Replacement replacement,
      String trigger)
  {
    shortcut = target.word;
    separator = " ".equals(trigger) && !replacement.appendSpace ? "" : trigger;
    inserted = replacement.phrase + separator;
    restored = shortcut + trigger;
    cursor = target.start + inserted.length();
  }

  static boolean isSeparator(String text)
  {
    return text.length() == 1 && " .,;:!?…)]}".indexOf(text.charAt(0)) >= 0;
  }

  static TextReplacementEdit find(Map<String, TextReplacements.Replacement> replacements, String separator,
      CharSequence text, int offset, int cursor, boolean endsAtDocument)
  {
    WordTarget target = WordTarget.find(text, offset, cursor, endsAtDocument, false);
    if (target == null || target.cursor != target.end)
      return null;
    TextReplacements.Replacement replacement = replacements.get(target.word);
    if (replacement == null)
    {
      // The IME may capitalize a shortcut at the start of a sentence.
      int first = target.word.codePointAt(0);
      int lower = Character.toLowerCase(first);
      if (first != lower)
        replacement = replacements.get(new String(Character.toChars(lower))
            + target.word.substring(Character.charCount(first)));
    }
    return replacement == null || replacement.phrase.equals(target.word) ? null
      : new TextReplacementEdit(target, replacement, separator);
  }

  boolean matches(CharSequence text, int offset, int relativeCursor)
  {
    int start = relativeCursor - inserted.length();
    return offset + relativeCursor == cursor && start >= 0
      && inserted.contentEquals(text.subSequence(start, relativeCursor));
  }
}
