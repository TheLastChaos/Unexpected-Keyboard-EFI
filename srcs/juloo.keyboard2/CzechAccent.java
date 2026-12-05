package juloo.keyboard2;

import java.text.Normalizer;

/** The letter immediately before a collapsed cursor. */
final class CzechAccent
{
  private static final String ACUTE_BASES = "aeiouy";
  private static final String ACUTE_LETTERS = "áéíóúý";
  private static final String CARON_BASES = "cdenrstuz";
  private static final String CARON_LETTERS = "čďěňřšťůž";

  final int start;
  final int end;
  private final String _original;
  private final char _base;

  private CzechAccent(int start, int end, String original, char base)
  {
    this.start = start;
    this.end = end;
    _original = original;
    _base = base;
  }

  static CzechAccent precedingLetter(CharSequence text, int cursor)
  {
    if (cursor <= 0 || cursor > text.length())
      return null;
    // Leave the text alone if the cursor is inside a decomposed letter.
    if (cursor < text.length() && isCombiningMark(Character.codePointAt(text, cursor)))
      return null;
    int start = cursor;
    int codepoint;
    do
    {
      codepoint = Character.codePointBefore(text, start);
      start -= Character.charCount(codepoint);
    } while (start > 0 && isCombiningMark(codepoint));
    String original = text.subSequence(start, cursor).toString();
    char base = Normalizer.normalize(original, Normalizer.Form.NFD).charAt(0);
    if (!((base >= 'a' && base <= 'z') || (base >= 'A' && base <= 'Z')))
      return null;
    return new CzechAccent(start, cursor, original, base);
  }

  boolean usesRing()
  {
    return _base == 'u' || _base == 'U';
  }

  /** Return null for an unsupported or already accented letter. */
  String replacement(boolean acute)
  {
    String bases = acute ? ACUTE_BASES : CARON_BASES;
    String letters = acute ? ACUTE_LETTERS : CARON_LETTERS;
    int index = bases.indexOf(Character.toLowerCase(_base));
    if (index < 0)
      return null;
    char letter = letters.charAt(index);
    String replacement = String.valueOf(Character.isUpperCase(_base)
        ? Character.toUpperCase(letter) : letter);
    return replacement.equals(Normalizer.normalize(_original, Normalizer.Form.NFC))
      ? null : replacement;
  }

  private static boolean isCombiningMark(int codepoint)
  {
    int type = Character.getType(codepoint);
    return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
      || type == Character.ENCLOSING_MARK;
  }
}
