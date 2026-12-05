package juloo.keyboard2;

import android.os.Build.VERSION;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;

/** Resolve the candidate bar's target against the editor input connection. */
public final class CurrentlyTypedWord
{
  private static final int TEXT_BEFORE = 256;
  private static final int TEXT_AFTER = 128;

  private final Handler _handler;
  private final Callback _callback;
  private final ExtractedTextRequest _request = new ExtractedTextRequest();
  private final Runnable _delayedRefresh = this::refresh_current_word;

  private Config _config;
  private InputConnection _ic;
  private WordTarget _target;
  private boolean _enabled;
  private boolean _hasSelection;

  public CurrentlyTypedWord(Handler handler, Callback callback)
  {
    _handler = handler;
    _callback = callback;
  }

  public WordTarget target()
  {
    return _target;
  }

  public boolean is_selection_not_empty()
  {
    return _hasSelection;
  }

  public void started(Config config, InputConnection ic)
  {
    _config = config;
    _ic = ic;
    _enabled = config.editor_config.should_show_candidates_view;
    _hasSelection = config.editor_config.initial_sel_start != config.editor_config.initial_sel_end;
    _target = null;
    refresh_current_word();
  }

  public void finished()
  {
    _handler.removeCallbacks(_delayedRefresh);
    _ic = null;
    _enabled = false;
    _hasSelection = false;
    publish(null);
  }

  /** Called after the editor has accepted commitText. */
  public void typed(String text)
  {
    _hasSelection = false;
    refresh_current_word(WordTarget.endsWithWordCharacter(text));
  }

  public void selection_updated(int oldSelStart, int newSelStart, int newSelEnd)
  {
    boolean hadSelection = _hasSelection;
    _hasSelection = newSelStart != newSelEnd;
    if (!_enabled)
      return;
    if (hadSelection || _hasSelection || _target == null || newSelStart != _target.cursor)
    {
      WordTarget actual = read_target(false);
      // A late cursor notification from an earlier commit can arrive after a
      // newer word was captured. Keep that newer word's typing state.
      if (_target == null || !_target.samePositionAndContext(actual))
        publish(actual);
    }
  }

  public void event_sent(int code, int meta)
  {
    if (!KeyEvent.isModifierKey(code))
      delayed_refresh();
  }

  /** Clear stale candidates immediately while a sent event is being handled. */
  public void delayed_refresh()
  {
    if (!_enabled)
      return;
    _handler.removeCallbacks(_delayedRefresh);
    publish(null);
    _handler.postDelayed(_delayedRefresh, 50);
  }

  public void refresh_current_word()
  {
    refresh_current_word(false);
  }

  public void refresh_current_word(boolean typing)
  {
    _handler.removeCallbacks(_delayedRefresh);
    publish(read_target(typing));
  }

  /** Reacquire the range before a candidate can modify the editor. */
  public WordTarget validate(WordTarget expected)
  {
    if (expected == null || !expected.samePositionAndContext(_target))
      return null;
    WordTarget actual = read_target(expected.canComplete);
    return expected.samePositionAndContext(actual) ? actual : null;
  }

  private void publish(WordTarget target)
  {
    _target = target;
    _callback.currently_typed_word(target);
  }

  private WordTarget read_target(boolean typing)
  {
    if (!_enabled || !_config.suggestions_enabled || _ic == null)
      return null;
    if (VERSION.SDK_INT >= 31)
    {
      SurroundingText surrounding = _ic.getSurroundingText(TEXT_BEFORE, TEXT_AFTER, 0);
      if (surrounding != null)
      {
        if (surrounding.getSelectionStart() != surrounding.getSelectionEnd())
          return null;
        if (surrounding.getOffset() >= 0)
        {
          CharSequence text = surrounding.getText();
          int cursor = surrounding.getSelectionStart();
          return WordTarget.find(text, surrounding.getOffset(), cursor,
              text != null && text.length() - cursor < TEXT_AFTER, typing);
        }
      }
    }

    // Some editors cannot supply an absolute offset for surrounding text.
    // Accept a complete extraction with a collapsed selection instead.
    ExtractedText extracted = _ic.getExtractedText(_request, 0);
    if (extracted == null || extracted.text == null || extracted.partialStartOffset != -1
        || extracted.startOffset < 0 || extracted.selectionStart != extracted.selectionEnd)
      return null;
    int cursor = extracted.selectionStart;
    if (cursor < 0 || cursor > extracted.text.length())
      return null;
    int start = Math.max(0, cursor - TEXT_BEFORE);
    int end = Math.min(extracted.text.length(), cursor + TEXT_AFTER);
    return WordTarget.find(extracted.text.subSequence(start, end), extracted.startOffset + start,
        cursor - start, end == extracted.text.length(), typing);
  }

  public interface Callback
  {
    void currently_typed_word(WordTarget target);
  }
}
