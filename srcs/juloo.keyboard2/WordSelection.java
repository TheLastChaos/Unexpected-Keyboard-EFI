package juloo.keyboard2;

import java.text.BreakIterator;
import java.util.Locale;

/** A complete word range, in UTF-16 offsets relative to the editor snapshot. */
final class WordSelection
{
  final int start;
  final int end;

  private WordSelection(int start, int end)
  {
    this.start = start;
    this.end = end;
  }

  static WordSelection atCursor(CharSequence text, int cursor,
      boolean startsAtDocument, boolean endsAtDocument)
  {
    if (text.length() == 0 || cursor < 0 || cursor > text.length())
      return null;

    String snapshot = text.toString();
    BreakIterator words = BreakIterator.getWordInstance(Locale.ROOT);
    words.setText(snapshot);
    int start = cursor == 0 ? 0 : words.preceding(cursor);
    if (start == BreakIterator.DONE)
      return null;
    int end = words.following(start);

    // At a boundary, prefer the word just typed. At a word's start after a
    // separator, select that word instead.
    if (!containsWordCharacter(snapshot, start, end) && end == cursor)
    {
      start = end;
      end = words.following(start);
      if (end == BreakIterator.DONE)
        return null;
    }
    if ((!startsAtDocument && start == 0) || (!endsAtDocument && end == snapshot.length())
        || !containsWordCharacter(snapshot, start, end))
      return null;
    return new WordSelection(start, end);
  }

  private static boolean containsWordCharacter(String text, int start, int end)
  {
    for (int i = start; i < end;)
    {
      int codePoint = text.codePointAt(i);
      if (Character.isLetterOrDigit(codePoint))
        return true;
      i += Character.charCount(codePoint);
    }
    return false;
  }
}
