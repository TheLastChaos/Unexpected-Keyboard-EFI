package juloo.keyboard2;

import android.view.inputmethod.InputConnection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Owns only the in-progress phrase, on the IME main thread, in one editor. */
final class DictationEditor
{
  private static final int CONTEXT = 32;
  private InputConnection connection;
  private final Reader reader;
  private int anchor = -1;
  private int expectedStart = -1, expectedEnd = -1;
  private String before = "", after = "", visible = "";
  private boolean composing, detached;
  private Pending pending;

  interface Reader
  {
    KeyEventHandler.CursorText read(InputConnection connection, int before, int after);
  }

  DictationEditor(InputConnection connection)
  {
    this(connection, KeyEventHandler::read_cursor_text);
  }

  DictationEditor(InputConnection connection, Reader reader)
  {
    this.connection = connection;
    this.reader = reader;
  }

  /** An edit while the decoder was busy can precede even the first hypothesis. */
  void beginPhrase(boolean editedSinceSpeechStarted)
  {
    endComposition();
    forgetPhrase();
    if (connection == null)
      return;
    detached = true;
    if (editedSinceSpeechStarted)
      return;
    KeyEventHandler.CursorText at = reader.read(connection, CONTEXT, CONTEXT);
    if (at == null)
      return;
    anchor = at.offset + at.cursor;
    expectedStart = expectedEnd = anchor;
    before = slice(at.text, Math.max(0, at.cursor - CONTEXT), at.cursor);
    after = slice(at.text, at.cursor, Math.min(at.text.length(), at.cursor + CONTEXT));
    detached = false;
  }

  /** A hypothesis is the whole utterance, never a suffix to append. */
  boolean update(String transcript, boolean isFinal)
  {
    if (connection == null || (!detached && anchor < 0) || transcript == null)
      return false;
    String phrase = transcript.trim();
    if (detached || !matchesEditor())
      return defer(phrase, isFinal);
    String next = phrase.isEmpty() ? "" :
        (needsSpace(before, phrase) ? " " : "") + phrase + (needsSpace(phrase, after) ? " " : "");
    if (next.equals(visible))
    {
      if (!isFinal) return false;
      boolean changed = endComposition();
      forgetPhrase();
      return changed;
    }

    connection.beginBatchEdit();
    try
    {
      // Editors can drop composing spans themselves. Delete only the verified
      // characters immediately before the caret, even if the span was dropped.
      if (!connection.finishComposingText())
        return defer(phrase, isFinal);
      composing = false;
      if (!visible.isEmpty() && !connection.deleteSurroundingText(visible.length(), 0))
        return defer(phrase, isFinal);
      if (!next.isEmpty())
      {
        composing = !isFinal && connection.setComposingText(next, 1);
        if (!composing && !connection.commitText(next, 1))
        {
          if (!visible.isEmpty() && !connection.commitText(visible, 1))
            visible = "";
          return defer(phrase, isFinal);
        }
      }
      visible = next;
      expectedStart = expectedEnd = anchor + visible.length();
      if (isFinal)
        forgetPhrase();
      return true;
    }
    finally
    {
      connection.endBatchEdit();
    }
  }

  /** Freeze the displayed text. The remainder is offered when the phrase finishes. */
  boolean beforeManualEdit()
  {
    boolean changed = endComposition();
    if (anchor >= 0)
    {
      anchor = -1;
      detached = true;
      before = after = "";
    }
    return changed;
  }

  private boolean defer(String phrase, boolean isFinal)
  {
    beforeManualEdit();
    if (isFinal)
    {
      pending = Pending.remainder(visible.trim(), phrase);
      forgetPhrase();
    }
    return false;
  }

  Pending takePending()
  {
    Pending result = pending;
    pending = null;
    return result;
  }

  /** A user's explicit insertion uses a fresh snapshot of the current collapsed caret. */
  boolean insertPending(String text)
  {
    if (text == null || text.trim().isEmpty() || connection == null)
      return false;
    beforeManualEdit();
    DictationEditor insertion = new DictationEditor(connection, reader);
    insertion.beginPhrase(false);
    return insertion.update(text, true);
  }

  /** Selection notifications can lag behind successive composing updates. */
  boolean selectionChanged(int start, int end)
  {
    if (connection == null || (start == expectedStart && end == expectedEnd))
      return false;
    if (anchor >= 0)
    {
      if (matchesEditor()) return false;
      beforeManualEdit();
    }
    else
    {
      // Speech onset can still be queued on the decoder thread. A real caret move
      // now must mark that utterance, while an old notification from our final must not.
      KeyEventHandler.CursorText at = reader.read(connection, 1, 1);
      if (at != null && (start != end || at.offset + at.cursor != start)) return false;
    }
    expectedStart = start;
    expectedEnd = end;
    return true;
  }

  /** Android replaced the connection while restarting the same field. Preserve unheard speech. */
  void reconnect(InputConnection next)
  {
    if (connection == null || connection == next)
      return;
    if (next == null)
    {
      close();
      return;
    }
    beforeManualEdit();
    connection = next;
    expectedStart = expectedEnd = -1;
  }

  void close()
  {
    endComposition();
    forgetPhrase();
    pending = null;
    connection = null;
  }

  private boolean endComposition()
  {
    boolean hadComposition = composing;
    if (composing && connection != null)
      connection.finishComposingText();
    composing = false;
    return hadComposition;
  }

  private boolean matchesEditor()
  {
    KeyEventHandler.CursorText at = reader.read(connection, before.length() + visible.length(), CONTEXT);
    if (at == null || at.offset + at.cursor != anchor + visible.length())
      return false;
    int start = at.cursor - visible.length();
    int left = start - before.length();
    return left >= 0 && before.contentEquals(at.text.subSequence(left, start))
      && visible.contentEquals(at.text.subSequence(start, at.cursor))
      && after.contentEquals(at.text.subSequence(at.cursor, Math.min(at.text.length(), at.cursor + CONTEXT)));
  }

  private void forgetPhrase()
  {
    anchor = -1;
    before = after = visible = "";
    composing = detached = false;
  }

  private static String slice(CharSequence text, int start, int end)
  {
    return text.subSequence(start, end).toString();
  }

  /** Join adjacent spoken words and sentences without adding spaces before punctuation. */
  private static boolean needsSpace(String left, String right)
  {
    if (left.isEmpty() || right.isEmpty())
      return false;
    int l = left.codePointBefore(left.length());
    int r = right.codePointAt(0);
    return (Character.isLetterOrDigit(l) || ".,!?;:…)]}”»".indexOf(l) >= 0)
      && (Character.isLetterOrDigit(r) || "([{„“".indexOf(r) >= 0);
  }

  static final class Pending
  {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+(?:['’][\\p{L}\\p{M}\\p{N}]+)*");
    final String text;
    final boolean review;

    private Pending(String text, boolean review)
    {
      this.text = text;
      this.review = review;
    }

    /** Skip the words already displayed, even if the final changes their punctuation or case.
        When recognition revises those words, show the full transcript for manual review. */
    static Pending remainder(String shown, String finalText)
    {
      if (finalText.isEmpty() || shown.equalsIgnoreCase(finalText))
        return null;
      if (shown.isEmpty())
        return new Pending(finalText, false);
      Matcher old = WORD.matcher(shown);
      Matcher current = WORD.matcher(finalText);
      if (!old.find())
        return new Pending(finalText, true);
      do
      {
        if (!current.find())
          return null;
        if (!old.group().equalsIgnoreCase(current.group()))
          return new Pending(finalText, true);
      } while (old.find());
      return current.find() ? new Pending(finalText.substring(current.start()), false) : null;
    }
  }
}
