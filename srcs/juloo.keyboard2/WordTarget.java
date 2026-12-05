package juloo.keyboard2;

/** The word the candidate bar is editing, with absolute UTF-16 offsets. */
public final class WordTarget
{
  public final String word;
  public final String sentenceBefore;
  public final int start;
  public final int end;
  public final int cursor;
  public final boolean canComplete;
  public final boolean atDocumentEnd;
  private final String _separatorsBeforeCursor;

  private WordTarget(String word, String sentenceBefore, int start, int end,
      int cursor, boolean canComplete, boolean atDocumentEnd, String separators)
  {
    this.word = word;
    this.sentenceBefore = sentenceBefore;
    this.start = start;
    this.end = end;
    this.cursor = cursor;
    this.canComplete = canComplete;
    this.atDocumentEnd = atDocumentEnd;
    _separatorsBeforeCursor = separators;
  }

  /** Find a complete word at or to the left of the cursor within this paragraph.
      The cursor argument is relative to the supplied editor snapshot. */
  public static WordTarget find(CharSequence text, int offset, int cursor,
      boolean endsAtDocument, boolean typing)
  {
    if (text == null || offset < 0 || cursor <= 0 || cursor > text.length()
        || splitsSurrogate(text, cursor))
      return null;

    int end = cursor;
    while (end > 0)
    {
      int previous = previousOffset(text, end);
      if (isWordAt(text, previous))
        break;
      if (isParagraphBreak(Character.codePointAt(text, previous)))
        return null;
      end = previous;
    }
    if (end == 0)
      return null;

    int start = end;
    while (start > 0)
    {
      int previous = previousOffset(text, start);
      if (!isWordAt(text, previous))
        break;
      start = previous;
    }
    while (end < text.length() && isWordAt(text, end))
      end += Character.charCount(Character.codePointAt(text, end));

    // If a snapshot ends inside the word, the omitted part cannot be edited safely.
    if ((start == 0 && offset != 0) || (end == text.length() && !endsAtDocument))
      return null;

    String word = text.subSequence(start, end).toString();
    if (!containsLetterOrDigit(word))
      return null;

    int sentenceStart = start;
    while (sentenceStart > 0)
    {
      int previous = previousOffset(text, sentenceStart);
      int c = Character.codePointAt(text, previous);
      if (isParagraphBreak(c) || c == '.' || c == '!' || c == '?' || c == '…')
        break;
      sentenceStart = previous;
    }

    String sentenceBefore = sentenceStart == 0 && offset != 0
      ? "" : text.subSequence(sentenceStart, start).toString();
    return new WordTarget(word, sentenceBefore,
        offset + start, offset + end, offset + cursor,
        typing && cursor == end, endsAtDocument && cursor == text.length(),
        end < cursor ? text.subSequence(end, cursor).toString() : "");
  }

  public boolean samePositionAndContext(WordTarget other)
  {
    return other != null && start == other.start && end == other.end && cursor == other.cursor
      && atDocumentEnd == other.atDocumentEnd && word.equals(other.word)
      && sentenceBefore.equals(other.sentenceBefore)
      && _separatorsBeforeCursor.equals(other._separatorsBeforeCursor);
  }

  public int cursorAfterReplacement(String replacement)
  {
    if (cursor >= end)
      return cursor + replacement.length() - (end - start);
    int inside = Math.min(cursor - start, replacement.length());
    return start + (splitsSurrogate(replacement, inside) ? inside - 1 : inside);
  }

  private static boolean containsLetterOrDigit(String word)
  {
    for (int i = 0; i < word.length();)
    {
      int c = word.codePointAt(i);
      if (Character.isLetterOrDigit(c))
        return true;
      i += Character.charCount(c);
    }
    return false;
  }

  private static boolean splitsSurrogate(CharSequence text, int index)
  {
    return index > 0 && index < text.length()
      && Character.isHighSurrogate(text.charAt(index - 1))
      && Character.isLowSurrogate(text.charAt(index));
  }

  private static int previousOffset(CharSequence text, int index)
  {
    return index - Character.charCount(Character.codePointBefore(text, index));
  }

  private static boolean isParagraphBreak(int cp)
  {
    return cp == '\n' || cp == '\r' || cp == '\u0085' || cp == '\u2028' || cp == '\u2029';
  }

  private static boolean isWordAt(CharSequence text, int index)
  {
    int c = Character.codePointAt(text, index);
    if (c == '\'' || c == '’')
    {
      // Apostrophes in contractions belong to the word. Quotes around it do not.
      return index > 0 && index + 1 < text.length()
        && isWordCharacter(Character.codePointBefore(text, index))
        && isWordCharacter(Character.codePointAt(text, index + 1));
    }
    return isWordCharacter(c);
  }

  private static boolean isWordCharacter(int c)
  {
    int type = Character.getType(c);
    return Character.isLetterOrDigit(c) || type == Character.NON_SPACING_MARK
      || type == Character.COMBINING_SPACING_MARK || type == Character.ENCLOSING_MARK;
  }

  static boolean endsWithWordCharacter(String text)
  {
    return !text.isEmpty() && isWordCharacter(text.codePointBefore(text.length()));
  }
}
