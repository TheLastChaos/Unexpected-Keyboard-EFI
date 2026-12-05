package juloo.keyboard2;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** A sentence and its absolute editor range, excluding surrounding whitespace. */
public final class SentenceTarget
{
  private static final Set<String> CZECH_ABBREVIATIONS = new HashSet<>(Arrays.asList(
      "např", "mj", "tj", "tzn", "tzv", "cca", "př", "č", "str", "obr", "odst",
      "r", "hod", "min", "p", "popř", "resp", "srov", "pozn", "angl", "lat",
      "atd", "apod", "aj", "event", "max", "prof", "doc", "ing", "arch",
      "mgr", "bc", "bca", "mudr", "mddr", "mvdr", "judr", "rndr", "phdr",
      "pharmdr", "thdr", "paeddr", "ph", "dis", "csc", "drsc"));
  private static final Set<String> ENGLISH_ABBREVIATIONS = new HashSet<>(Arrays.asList(
      "mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "vs", "e.g", "i.e", "fig", "no"));

  public final String text;
  public final int start;
  public final int end;
  public final int cursor;
  public final boolean unfinished;
  private final int precedingBoundary;
  private final int followingBoundary;
  private final String leadingSpace;
  private final String trailingSpace;

  private SentenceTarget(String text, int start, int end, int cursor, boolean unfinished,
      int precedingBoundary, int followingBoundary, String leadingSpace, String trailingSpace)
  {
    this.text = text;
    this.start = start;
    this.end = end;
    this.cursor = cursor;
    this.unfinished = unfinished;
    this.precedingBoundary = precedingBoundary;
    this.followingBoundary = followingBoundary;
    this.leadingSpace = leadingSpace;
    this.trailingSpace = trailingSpace;
  }

  /** Resolve the sentence at the cursor or the finished sentence just to its left.
      Cursor is relative to the snapshot. Offset is that snapshot's editor start. */
  public static SentenceTarget find(CharSequence snapshot, int offset, int cursor,
      boolean endsAtDocument)
  {
    return find(snapshot, offset, cursor, endsAtDocument, "cs");
  }

  public static SentenceTarget find(CharSequence snapshot, int offset, int cursor,
      boolean endsAtDocument, String language)
  {
    if (snapshot == null || offset < 0 || cursor < 0 || cursor > snapshot.length()
        || splitsSurrogate(snapshot, cursor))
      return null;

    int paragraphStart = cursor;
    while (paragraphStart > 0 && !isParagraphBreak(snapshot.charAt(paragraphStart - 1)))
      paragraphStart--;
    int paragraphEnd = cursor;
    while (paragraphEnd < snapshot.length() && !isParagraphBreak(snapshot.charAt(paragraphEnd)))
      paragraphEnd++;

    int boundaryBefore = paragraphStart > 0 || offset == 0 ? paragraphStart : -1;
    boolean closedRight = paragraphEnd < snapshot.length() || endsAtDocument;
    int start = skipWhitespace(snapshot, paragraphStart, paragraphEnd);
    if (start == paragraphEnd || cursor < start)
      return null;

    Set<String> abbreviations = "en".equals(language) ? ENGLISH_ABBREVIATIONS : CZECH_ABBREVIATIONS;
    int i = start;
    while (i < paragraphEnd)
    {
      if (!endsSentence(snapshot, i, start, paragraphEnd, abbreviations))
      {
        i++;
        continue;
      }

      int end = i + 1;
      while (end < paragraphEnd && isSentenceMark(snapshot.charAt(end)))
        end++;
      while (end < paragraphEnd && isClosingMark(snapshot.charAt(end)))
        end++;
      int next = skipWhitespace(snapshot, end, paragraphEnd);
      if (cursor <= end || cursor < next || next == paragraphEnd)
      {
        if (end == paragraphEnd && !closedRight)
          return null;
        return make(snapshot, offset, cursor, start, end, boundaryBefore, next, false);
      }
      boundaryBefore = end;
      start = next;
      i = next;
    }

    if (!closedRight)
      return null;
    int end = trimEnd(snapshot, start, paragraphEnd);
    return make(snapshot, offset, cursor, start, end, boundaryBefore, paragraphEnd, true);
  }

  private static SentenceTarget make(CharSequence text, int offset, int cursor,
      int start, int end, int before, int after, boolean unfinished)
  {
    if (before < 0 || end <= start)
      return null;
    String source = text.subSequence(start, end).toString();
    if (!hasLetterOrDigit(source))
      return null;
    return new SentenceTarget(source, offset + start, offset + end, offset + cursor,
        unfinished, offset + before, offset + after, text.subSequence(before, start).toString(),
        text.subSequence(end, after).toString());
  }

  public boolean samePositionAndContext(SentenceTarget other)
  {
    return other != null && start == other.start && end == other.end && cursor == other.cursor
      && unfinished == other.unfinished && precedingBoundary == other.precedingBoundary
      && followingBoundary == other.followingBoundary && text.equals(other.text)
      && leadingSpace.equals(other.leadingSpace) && trailingSpace.equals(other.trailingSpace);
  }

  /** The part of the trailing whitespace already to the left of the caret. */
  String trailingSpaceBeforeCursor()
  {
    return trailingSpace.substring(0, Math.max(0, cursor - end));
  }

  /** Keep original editor separators outside the replacement and leave unfinished text open. */
  public String prepareCorrection(String modelText)
  {
    if (modelText == null)
      return null;
    int left = skipWhitespace(modelText, 0, modelText.length());
    String correction = modelText.substring(left, trimEnd(modelText, left, modelText.length()));
    int last = finalPunctuationPosition(correction);
    int originalLast = finalPunctuationPosition(text);
    if (unfinished && last >= 0 && correction.charAt(last) == '.'
        && (originalLast < 0 || text.charAt(originalLast) != '.'))
    {
      int firstPeriod = last;
      while (firstPeriod > 0 && correction.charAt(firstPeriod - 1) == '.')
        firstPeriod--;
      int beforePeriod = trimEnd(correction, 0, firstPeriod);
      correction = correction.substring(0, beforePeriod) + correction.substring(last + 1);
    }
    if (correction.equals(text) || !hasLetterOrDigit(correction))
      return null;
    for (int i = 0; i < correction.length(); i++)
      if (isParagraphBreak(correction.charAt(i)))
        return null;
    return correction;
  }

  /** Map the old caret through the replacement, retaining any separators to its left. */
  public int cursorAfterReplacement(String replacement)
  {
    if (cursor >= end)
      return cursor + replacement.length() - text.length();
    int relative = cursor - start;
    int prefix = sharedPrefix(text, replacement);
    if (relative <= prefix)
      return cursor;

    int suffix = sharedSuffix(text, replacement, prefix);
    int editedEnd = text.length() - suffix;
    int replacementEnd = replacement.length() - suffix;
    int next = relative >= editedEnd ? replacementEnd + relative - editedEnd
      : Math.min(relative, replacementEnd);
    return start + (splitsSurrogate(replacement, next) ? next - 1 : next);
  }

  private static int sharedPrefix(String source, String replacement)
  {
    int i = 0;
    while (i < source.length() && i < replacement.length()
        && source.codePointAt(i) == replacement.codePointAt(i))
      i += Character.charCount(source.codePointAt(i));
    return i;
  }

  private static int sharedSuffix(String source, String replacement, int prefix)
  {
    int count = 0;
    while (source.length() - count > prefix && replacement.length() - count > prefix)
    {
      int cp = source.codePointBefore(source.length() - count);
      if (cp != replacement.codePointBefore(replacement.length() - count))
        break;
      count += Character.charCount(cp);
    }
    return count;
  }

  private static boolean endsSentence(CharSequence text, int i, int start, int end,
      Set<String> abbreviations)
  {
    char mark = text.charAt(i);
    if (mark != '.')
      return mark == '!' || mark == '?';
    if (i + 1 < end && isSentenceMark(text.charAt(i + 1)))
      return true;
    if (i > start && i + 1 < end
        && Character.isDigit(text.charAt(i - 1)) && Character.isDigit(text.charAt(i + 1)))
      return false;
    if (i + 1 < end && Character.isLowerCase(text.charAt(i + 1)))
      return false; // Period inside a compact expression such as a domain or abbreviation.

    int wordStart = i;
    while (wordStart > start && (Character.isLetter(text.charAt(wordStart - 1))
        || (wordStart >= start + 2 && text.charAt(wordStart - 1) == '.'
          && Character.isLetter(text.charAt(wordStart - 2)))))
      wordStart--;
    String word = text.subSequence(wordStart, i).toString().toLowerCase(Locale.ROOT);
    if (abbreviations.contains(word))
      return false;
    if (i - wordStart == 1 && Character.isUpperCase(text.charAt(wordStart)))
    {
      int following = skipWhitespace(text, i + 1, end);
      if (following < end && Character.isUpperCase(text.charAt(following)))
        return false; // An initial before a name.
    }
    return true;
  }

  private static int finalPunctuationPosition(String text)
  {
    int i = text.length() - 1;
    while (i >= 0 && (isClosingMark(text.charAt(i)) || isWhitespace(text.charAt(i))))
      i--;
    return i >= 0 && isSentenceMark(text.charAt(i)) ? i : -1;
  }

  private static int skipWhitespace(CharSequence text, int start, int end)
  {
    while (start < end && isWhitespace(text.charAt(start)))
      start++;
    return start;
  }

  private static int trimEnd(CharSequence text, int start, int end)
  {
    while (end > start && isWhitespace(text.charAt(end - 1)))
      end--;
    return end;
  }

  private static boolean hasLetterOrDigit(String text)
  {
    for (int i = 0; i < text.length();)
    {
      int cp = text.codePointAt(i);
      if (Character.isLetterOrDigit(cp))
        return true;
      i += Character.charCount(cp);
    }
    return false;
  }

  private static boolean isWhitespace(char c)
  {
    return Character.isWhitespace(c) || Character.isSpaceChar(c);
  }

  private static boolean isParagraphBreak(char c)
  {
    return c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029';
  }

  private static boolean isSentenceMark(char c)
  {
    return c == '.' || c == '!' || c == '?';
  }

  private static boolean isClosingMark(char c)
  {
    return c == '"' || c == '\'' || c == '’' || c == '“' || c == '”'
      || c == '»' || c == '›' || c == ')' || c == ']' || c == '}';
  }

  private static boolean splitsSurrogate(CharSequence text, int cursor)
  {
    return cursor > 0 && cursor < text.length()
      && Character.isHighSurrogate(text.charAt(cursor - 1))
      && Character.isLowSurrogate(text.charAt(cursor));
  }
}
