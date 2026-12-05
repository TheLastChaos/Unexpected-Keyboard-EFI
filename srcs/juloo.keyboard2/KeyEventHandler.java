package juloo.keyboard2;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.SurroundingText;
import java.util.Iterator;
import java.util.Map;
import juloo.keyboard2.suggestions.Suggestions;

public final class KeyEventHandler
  implements Config.IKeyEventHandler,
             ClipboardHistoryService.ClipboardPasteCallback,
             CurrentlyTypedWord.Callback
{
  Config _config;
  IReceiver _recv;
  Autocapitalisation _autocap;
  Suggestions _suggestions;
  CurrentlyTypedWord _typedword;
  /** State of the system modifiers. It is updated whether a modifier is down
      or up and a corresponding key event is sent. */
  Pointers.Modifiers _mods;
  /** Consistent with [_mods]. This is a mutable state rather than computed
      from [_mods] to ensure that the meta state is correct while up and down
      events are sent for the modifier keys. */
  int _meta_state = 0;
  /** Whether to force sending arrow keys to move the cursor when
      [setSelection] could be used instead. */
  boolean _move_cursor_force_fallback = false;
  private final Context _context;
  private AutoCorrectionUndo _autoUndo;
  private boolean _undoOnBackspace;
  private TextReplacementEdit _replacementUndo;
  private WordTarget _touchTarget;
  private WordTouchEvidence.LetterTap[] _wordTaps;
  private WordTouchEvidence.LetterTap _committingTap;
  private String _committingLetter;
  private int _composing_start = -1;
  private int _composing_end = -1;
  private final Runnable _refresh_accent_label = this::refresh_previous_accent_context;

  public KeyEventHandler(Context context, Config conf, IReceiver recv, Suggestions sg)
  {
    _context = context;
    _config = conf;
    _recv = recv;
    Handler handler = recv.getHandler();
    _autocap = new Autocapitalisation(handler,
        this.new Autocapitalisation_callback());
    _mods = Pointers.Modifiers.EMPTY;
    _suggestions = sg;
    _typedword = new CurrentlyTypedWord(handler, this);
  }

  /** Editing just started. */
  public void started()
  {
    InputConnection ic = _recv.getCurrentInputConnection();
    _autocap.started(_config, ic);
    _autoUndo = null;
    _undoOnBackspace = false;
    _replacementUndo = null;
    _touchTarget = null;
    _wordTaps = null;
    _suggestions.started();
    _typedword.started(_config, ic);
    _move_cursor_force_fallback =
      _config.editor_config.should_move_cursor_force_fallback;
    _composing_start = -1;
    _composing_end = -1;
    refresh_previous_accent_context();
  }

  public void finished()
  {
    _suggestions.finished();
    _typedword.finished();
    _autoUndo = null;
    _undoOnBackspace = false;
    _replacementUndo = null;
    _touchTarget = null;
    _wordTaps = null;
    _recv.getHandler().removeCallbacks(_refresh_accent_label);
  }

  /** Selection or composition has been updated. */
  public void selection_updated(int oldSelStart, int newSelStart, int newSelEnd,
      int composingStart, int composingEnd)
  {
    _composing_start = composingStart;
    _composing_end = composingEnd;
    if (_autoUndo != null && (newSelStart != newSelEnd || newSelStart != _autoUndo.cursor))
      _undoOnBackspace = false;
    // An earlier selection notification can arrive after the expansion has committed.
    if (_replacementUndo != null && (newSelStart != newSelEnd || newSelStart != _replacementUndo.cursor)
        && !replacement_at_caret(_recv.getCurrentInputConnection(), _replacementUndo))
      _replacementUndo = null;
    _autocap.selection_updated(oldSelStart, newSelStart);
    _typedword.selection_updated(oldSelStart, newSelStart, newSelEnd);
    schedule_accent_label_refresh();
  }

  void refresh_previous_accent_context()
  {
    if (!_recv.shows_previous_accent_key())
      return;
    InputConnection conn = _recv.getCurrentInputConnection();
    CursorText context = conn == null ? null : read_cursor_text(conn, 16, 2);
    CzechAccent letter = context == null ? null : context.previous_letter();
    _recv.set_previous_accent_ring(letter != null && letter.usesRing());
  }

  private void schedule_accent_label_refresh()
  {
    if (_recv.shows_previous_accent_key())
    {
      Handler handler = _recv.getHandler();
      handler.removeCallbacks(_refresh_accent_label);
      handler.post(_refresh_accent_label);
    }
  }

  /** A key is being pressed. There will not necessarily be a corresponding
      [key_up] event. */
  @Override
  public void key_down(KeyValue key, boolean isSwipe)
  {
    if (key == null)
      return;
    // Stop auto capitalisation when pressing some keys
    switch (key.getKind())
    {
      case Modifier:
        switch (key.getModifier())
        {
          case CTRL:
          case ALT:
          case META:
            _autocap.stop();
            break;
        }
        break;
      case Compose_pending:
        _autocap.stop();
        break;
      case Slider:
        _recv.before_manual_edit();
        _replacementUndo = null;
        // Don't wait for the next key_up and move the cursor right away. This
        // is called after the trigger distance have been travelled.
        handle_slider(key.getSlider(), key.getSliderRepeat(), true);
        break;
      default: break;
    }
  }

  /** A key has been released. */
  @Override
  public void key_up(KeyValue key, Pointers.Modifiers mods)
  {
    key_up(key, mods, null);
  }

  @Override
  public void key_up(KeyValue key, Pointers.Modifiers mods, WordTouchEvidence.LetterTap tap)
  {
    if (key == null)
      return;
    if (key.getKind() != KeyValue.Kind.Editing || key.getEditing() != KeyValue.Editing.BACKSPACE)
    {
      _undoOnBackspace = false;
      _replacementUndo = null;
    }
    if (key.getKind() != KeyValue.Kind.Modifier && key.getKind() != KeyValue.Kind.Compose_pending
        && (key.getKind() != KeyValue.Kind.Event || key.getEvent() == KeyValue.Event.ACTION))
      _recv.before_manual_edit();
    Pointers.Modifiers old_mods = _mods;
    update_meta_state(mods);
    switch (key.getKind())
    {
      case Char: send_keyboard_text(String.valueOf(key.getChar()), tap); break;
      case String: send_keyboard_text(key.getString(), null); break;
      case Event: _recv.handle_event_key(key.getEvent()); break;
      case Keyevent: send_key_down_up(key.getKeyevent()); break;
      case Modifier: break;
      case Editing: handle_editing_key(key.getEditing()); break;
      case Compose_pending: _recv.set_compose_pending(true); break;
      case Slider: handle_slider(key.getSlider(), key.getSliderRepeat(), false); break;
      case Macro: evaluate_macro(key.getMacro()); break;
      case Stateful: handle_stateful(key.getStateful()); break;
    }
    update_meta_state(old_mods);
  }

  @Override
  public void mods_changed(Pointers.Modifiers mods)
  {
    update_meta_state(mods);
  }

  @Override
  public void suggestion_entered(String text)
  {
    if (!is_published_suggestion(text))
      return;
    _recv.before_manual_edit();
    WordTarget target = _typedword.validate(_suggestions.target);
    if (target == null)
    {
      _typedword.refresh_current_word();
      return;
    }
    boolean append_space = _config.suggestions_add_space
      && target.cursor == target.end && target.atDocumentEnd;
    if (text.equals(target.word))
    {
      if (append_space)
      {
        _autoUndo = null;
        _undoOnBackspace = false;
        _replacementUndo = null;
        send_text(" ");
      }
      return;
    }
    String replacement = append_space ? text + " " : text;
    if (replace_target(target, replacement))
    {
      _autoUndo = null;
      _undoOnBackspace = false;
      _replacementUndo = null;
      if (append_space)
        _autocap.typed(" ");
      refresh_after_replacement();
    }
  }

  private boolean is_published_suggestion(String text)
  {
    if (text == null)
      return false;
    for (int i = 0; i < _suggestions.count; i++)
      if (text.equals(_suggestions.suggestions[i]))
        return true;
    return text.equals(_suggestions.emoji_suggestion);
  }

  @Override
  public void paste_from_clipboard_pane(String content)
  {
    _recv.before_manual_edit();
    _undoOnBackspace = false;
    _replacementUndo = null;
    send_text(content);
  }

  @Override
  public void currently_typed_word(WordTarget target)
  {
    WordTouchEvidence touch = update_word_taps(target);
    if (_autoUndo != null && !_autoUndo.matches(target))
    {
      _autoUndo = null;
      _undoOnBackspace = false;
    }
    _suggestions.currently_typed_word(target, touch, _autoUndo == null ? null : _autoUndo.original);
    _recv.sentence_context_changed();
  }

  private WordTouchEvidence update_word_taps(WordTarget target)
  {
    WordTarget previous = _touchTarget;
    WordTouchEvidence.LetterTap[] previous_taps = _wordTaps;
    _touchTarget = target;
    if (target == null)
    {
      _wordTaps = null;
      return WordTouchEvidence.EMPTY;
    }
    boolean same_start = previous != null && previous.start == target.start;
    if (same_start && previous.word.equals(target.word))
      return previous_taps == null ? WordTouchEvidence.EMPTY : new WordTouchEvidence(previous_taps);

    _wordTaps = null;
    if (_committingTap == null || _committingLetter.length() != 1)
      return WordTouchEvidence.EMPTY;
    int index = target.cursor - target.start - 1;
    if (index < 0 || index >= target.word.length()
        || target.word.charAt(index) != _committingLetter.charAt(0))
      return WordTouchEvidence.EMPTY;

    _wordTaps = new WordTouchEvidence.LetterTap[target.word.length()];
    if (same_start && previous_taps != null && index <= previous.word.length()
        && previous.word.equals(target.word.substring(0, index) + target.word.substring(index + 1)))
    {
      System.arraycopy(previous_taps, 0, _wordTaps, 0, index);
      System.arraycopy(previous_taps, index, _wordTaps, index + 1, previous_taps.length - index);
    }
    _wordTaps[index] = _committingTap;
    return new WordTouchEvidence(_wordTaps);
  }

  public void dictionary_changed()
  {
    WordTarget target = _typedword.target();
    if (target == null)
      _typedword.refresh_current_word();
    else
      currently_typed_word(target);
  }

  /** Update [_mods] to be consistent with the [mods], sending key events if
      needed. */
  void update_meta_state(Pointers.Modifiers mods)
  {
    // Released modifiers
    Iterator<KeyValue> it = _mods.diff(mods);
    while (it.hasNext())
      sendMetaKeyForModifier(it.next(), false);
    // Activated modifiers
    it = mods.diff(_mods);
    while (it.hasNext())
      sendMetaKeyForModifier(it.next(), true);
    _mods = mods;
  }

  // private void handleDelKey(int before, int after)
  // {
  //  CharSequence selection = getCurrentInputConnection().getSelectedText(0);

  //  if (selection != null && selection.length() > 0)
  //  getCurrentInputConnection().commitText("", 1);
  //  else
  //  getCurrentInputConnection().deleteSurroundingText(before, after);
  // }

  void sendMetaKey(int eventCode, int meta_flags, boolean down)
  {
    if (down)
    {
      _meta_state = _meta_state | meta_flags;
      send_keyevent(KeyEvent.ACTION_DOWN, eventCode, _meta_state);
    }
    else
    {
      send_keyevent(KeyEvent.ACTION_UP, eventCode, _meta_state);
      _meta_state = _meta_state & ~meta_flags;
    }
  }

  void sendMetaKeyForModifier(KeyValue kv, boolean down)
  {
    switch (kv.getKind())
    {
      case Modifier:
        switch (kv.getModifier())
        {
          case CTRL:
            sendMetaKey(KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.META_CTRL_LEFT_ON | KeyEvent.META_CTRL_ON, down);
            break;
          case ALT:
            sendMetaKey(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_LEFT_ON | KeyEvent.META_ALT_ON, down);
            break;
          case SHIFT:
            sendMetaKey(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_LEFT_ON | KeyEvent.META_SHIFT_ON, down);
            break;
          case META:
            sendMetaKey(KeyEvent.KEYCODE_META_LEFT, KeyEvent.META_META_LEFT_ON | KeyEvent.META_META_ON, down);
            break;
          default:
            break;
        }
        break;
    }
  }

  void send_key_down_up(int keyCode)
  {
    send_key_down_up(keyCode, _meta_state);
  }

  /** Ignores currently pressed system modifiers. */
  void send_key_down_up(int keyCode, int metaState)
  {
    send_keyevent(KeyEvent.ACTION_DOWN, keyCode, metaState);
    send_keyevent(KeyEvent.ACTION_UP, keyCode, metaState);
  }

  void send_keyevent(int eventAction, int eventCode, int metaState)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    conn.sendKeyEvent(new KeyEvent(1, 1, eventAction, eventCode, 0,
          metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
          KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
    if (eventAction == KeyEvent.ACTION_UP)
    {
      _autocap.event_sent(eventCode, metaState);
      _typedword.event_sent(eventCode, metaState);
      schedule_accent_label_refresh();
    }
  }

  private void send_keyboard_text(String text, WordTouchEvidence.LetterTap tap)
  {
    if (!try_text_replacement(text))
      send_text(text, tap);
  }

  void send_text(String text)
  {
    send_text(text, null);
  }

  private void send_text(String text, WordTouchEvidence.LetterTap tap)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    _autocap.typed(text);
    if (conn.commitText(text, 1))
    {
      _composing_start = -1;
      _composing_end = -1;
      _committingTap = tap;
      _committingLetter = text;
      try
      {
        _typedword.typed(text);
      }
      finally
      {
        _committingTap = null;
        _committingLetter = null;
      }
    }
    schedule_accent_label_refresh();
  }

  /** Capture bounded editor context only while sentence suggestions are enabled. */
  SentenceTarget sentence_target(String language)
  {
    if (!_config.suggestions_enabled || !_config.editor_config.allow_sentence_correction)
      return null;
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return null;
    final int contextLimit = 1024;
    CursorText context = read_cursor_text(conn, contextLimit, contextLimit);
    if (context == null)
      return null;
    int offset = Math.max(0, context.cursor - contextLimit);
    int end = Math.min(context.text.length(), context.cursor + contextLimit);
    return SentenceTarget.find(context.text.subSequence(offset, end), context.offset + offset,
        context.cursor - offset, context.endComplete && end == context.text.length(), language);
  }

  void apply_sentence(SentenceTarget shown, String replacement, String language)
  {
    _recv.before_manual_edit();
    SentenceTarget current = sentence_target(language);
    if (shown != null && current != null && shown.samePositionAndContext(current)
        && replace_sentence_target(current, replacement))
    {
      _autoUndo = null;
      _undoOnBackspace = false;
      _replacementUndo = null;
      refresh_after_replacement();
    }
    else
      _recv.sentence_context_changed();
  }

  private boolean replace_sentence_target(SentenceTarget target, String replacement)
  {
    if (target.cursor < target.end)
      return replace_range(target.start, target.end, target.cursor,
          target.cursorAfterReplacement(replacement), replacement);

    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null || has_system_modifiers()
        || !replace_sentence_before_caret(conn, target, replacement, _composing_start >= 0))
      return false;
    _composing_start = -1;
    _composing_end = -1;
    return true;
  }

  static boolean replace_sentence_before_caret(InputConnection conn, SentenceTarget target,
      String replacement, boolean composing)
  {
    if (target.cursor < target.end)
      return false;
    String separator = target.trailingSpaceBeforeCursor();
    return replace_text_before_caret(conn, target.text + separator, replacement + separator, composing);
  }

  private boolean replace_target(WordTarget target, String replacement)
  {
    if (target.cursor != target.end)
      return replace_range(target.start, target.end, target.cursor,
          target.cursorAfterReplacement(replacement), replacement);

    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null || has_system_modifiers()
        || !replace_text_before_caret(conn, target.word, replacement, _composing_start >= 0))
      return false;
    _composing_start = -1;
    _composing_end = -1;
    return true;
  }

  /** A validated range immediately before the caret needs no absolute selection. */
  static boolean replace_text_before_caret(InputConnection conn, String original,
      String replacement, boolean composing)
  {
    conn.beginBatchEdit();
    try
    {
      if (composing && !conn.finishComposingText())
        return false;
      if (!conn.deleteSurroundingText(original.length(), 0))
        return false;
      if (conn.commitText(replacement, 1))
        return true;
      conn.commitText(original, 1);
      return false;
    }
    finally
    {
      conn.endBatchEdit();
    }
  }

  /** Replace a validated range and restore the cursor relative to the retained text. */
  private boolean replace_range(int start, int end, int originalCursor, int cursor, String replacement)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null || !can_set_selection(conn))
      return false;
    if (_composing_start >= 0 && !conn.finishComposingText())
      return false;
    // Some editors defer selection updates until batch edits end. Establish
    // and confirm the selection before batching the replacement itself.
    if (!conn.setSelection(start, end))
      return false;
    if (!selection_matches(conn, start, end))
    {
      conn.setSelection(originalCursor, originalCursor);
      return false;
    }
    conn.beginBatchEdit();
    try
    {
      if (!conn.commitText(replacement, 1))
      {
        conn.setSelection(originalCursor, originalCursor);
        return false;
      }
      if (cursor != start + replacement.length())
        conn.setSelection(cursor, cursor);
      _composing_start = -1;
      _composing_end = -1;
      return true;
    }
    finally
    {
      conn.endBatchEdit();
    }
  }

  private boolean selection_matches(InputConnection conn, int start, int end)
  {
    if (VERSION.SDK_INT >= 31)
    {
      SurroundingText text = conn.getSurroundingText(1, 1, 0);
      if (text != null && text.getOffset() >= 0)
      {
        int offset = text.getOffset();
        return offset + Math.min(text.getSelectionStart(), text.getSelectionEnd()) == start
          && offset + Math.max(text.getSelectionStart(), text.getSelectionEnd()) == end;
      }
    }
    ExtractedText text = get_cursor_pos(conn);
    return text != null && text.startOffset >= 0 && text.partialStartOffset == -1
      && text.startOffset + Math.min(text.selectionStart, text.selectionEnd) == start
      && text.startOffset + Math.max(text.selectionStart, text.selectionEnd) == end;
  }

  void dictation_text_changed()
  {
    _autoUndo = null;
    _undoOnBackspace = false;
    _replacementUndo = null;
    refresh_after_replacement();
  }

  private void refresh_after_replacement()
  {
    _typedword.refresh_current_word();
    schedule_accent_label_refresh();
  }

  /** See {!InputConnection.performContextMenuAction}. */
  void send_context_menu_action(int id)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    if (conn.performContextMenuAction(id) && id != android.R.id.copy)
      _typedword.delayed_refresh();
    schedule_accent_label_refresh();
  }

  @SuppressLint("InlinedApi")
  void handle_editing_key(KeyValue.Editing ev)
  {
    switch (ev)
    {
      case COPY: if(_typedword.is_selection_not_empty()) send_context_menu_action(android.R.id.copy); break;
      case PASTE: send_context_menu_action(android.R.id.paste); break;
      case CUT: if(_typedword.is_selection_not_empty()) send_context_menu_action(android.R.id.cut); break;
      case SELECT_ALL: send_context_menu_action(android.R.id.selectAll); break;
      case SELECT_WORD: select_word(); break;
      case SHARE: send_context_menu_action(android.R.id.shareText); break;
      case PASTE_PLAIN: send_context_menu_action(android.R.id.pasteAsPlainText); break;
      case UNDO: send_context_menu_action(android.R.id.undo); break;
      case REDO: send_context_menu_action(android.R.id.redo); break;
      case REPLACE: send_context_menu_action(android.R.id.replaceText); break;
      case ASSIST: send_context_menu_action(android.R.id.textAssist); break;
      case AUTOFILL: send_context_menu_action(android.R.id.autofill); break;
      case DELETE_WORD: send_key_down_up(KeyEvent.KEYCODE_DEL, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON); break;
      case FORWARD_DELETE_WORD: send_key_down_up(KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON); break;
      case SELECTION_CANCEL: cancel_selection(); break;
      case SPACE_BAR:
      case SPACE_TRACKPAD: handle_space_bar(); break;
      case BACKSPACE: handle_backspace(); break;
      case ACCENT_PREVIOUS_ACUTE: accent_previous_letter(true); break;
      case ACCENT_PREVIOUS_CARON: accent_previous_letter(false); break;
    }
  }

  private void select_word()
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null || !can_set_selection(conn))
      return;
    CursorText context = read_cursor_text(conn, 256, 256);
    if (context == null)
      return;
    WordSelection word = WordSelection.atCursor(context.text, context.cursor,
        context.offset == 0, context.endComplete);
    if (word != null && conn.setSelection(context.offset + word.start, context.offset + word.end))
    {
      _typedword.delayed_refresh();
      schedule_accent_label_refresh();
    }
  }

  private void accent_previous_letter(boolean acute)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    boolean composing = _composing_start >= 0 && _composing_end > _composing_start;
    // A composing word can extend past the cursor in either direction.
    int before = composing ? 256 : 16;
    int after = composing ? 256 : 2;
    CursorText context = read_cursor_text(conn, before, after);
    CzechAccent letter = context == null ? null : context.previous_letter();
    String replacement = letter == null ? null : letter.replacement(acute);
    if (replacement == null)
      return;
    conn.beginBatchEdit();
    try
    {
      if (composing)
        replace_during_composition(conn, context, letter, replacement);
      else if (conn.deleteSurroundingText(letter.end - letter.start, 0))
        conn.commitText(replacement, 1);
    }
    finally
    {
      conn.endBatchEdit();
    }
    // An accent applied while typing is still part of the current word.
    WordTarget previous = _typedword.target();
    _typedword.refresh_current_word(previous != null && previous.canComplete);
    schedule_accent_label_refresh();
  }

  private void replace_during_composition(InputConnection conn, CursorText context,
      CzechAccent letter, String replacement)
  {
    if (context.offset < 0)
      return;
    int composing_start = _composing_start - context.offset;
    int composing_end = _composing_end - context.offset;
    if (composing_start < 0 || composing_end > context.text.length())
      return;
    int delta = replacement.length() - (letter.end - letter.start);
    if (letter.start >= composing_start && letter.end <= composing_end)
    {
      String text = context.text.subSequence(composing_start, letter.start).toString()
        + replacement + context.text.subSequence(letter.end, composing_end);
      if (conn.setComposingText(text, 1))
      {
        _composing_end += delta;
        if (letter.end != composing_end)
        {
          int cursor = context.offset + letter.start + replacement.length();
          conn.setSelection(cursor, cursor);
        }
      }
    }
    else if (VERSION.SDK_INT >= 34
        && (letter.end <= composing_start || letter.start >= composing_end))
    {
      // Restore composition after replacing text outside its range.
      if (conn.replaceText(context.offset + letter.start, context.offset + letter.end,
            replacement, 1, null))
      {
        if (letter.end <= composing_start)
        {
          _composing_start += delta;
          _composing_end += delta;
        }
        conn.setComposingRegion(_composing_start, _composing_end);
      }
    }
  }

  static CursorText read_cursor_text(InputConnection conn, int before, int after)
  {
    // Read text and selection together, including after taps in the editor
    // and when the previous selection notification has yet to arrive.
    if (VERSION.SDK_INT >= 31)
    {
      SurroundingText surrounding = conn.getSurroundingText(before, after, 0);
      if (surrounding != null && surrounding.getSelectionStart() != surrounding.getSelectionEnd())
        return null;
      // The default implementation reports offset -1 and can mistake an
      // unavailable getSelectedText result for a collapsed selection.
      if (surrounding != null && surrounding.getOffset() >= 0)
      {
        CharSequence text = surrounding.getText();
        int cursor = surrounding.getSelectionStart();
        return CursorText.from(text, cursor, surrounding.getSelectionEnd(),
            surrounding.getOffset(), text.length() - cursor < after);
      }
    }
    ExtractedText extracted = get_cursor_pos(conn);
    if (extracted == null || extracted.partialStartOffset != -1 || extracted.startOffset < 0)
      return null;
    return CursorText.from(extracted.text, extracted.selectionStart,
        extracted.selectionEnd, extracted.startOffset, true);
  }

  static final class CursorText
  {
    final CharSequence text;
    final int cursor;
    final int offset;
    final boolean endComplete;

    private CursorText(CharSequence text, int cursor, int offset, boolean endComplete)
    {
      this.text = text;
      this.cursor = cursor;
      this.offset = offset;
      this.endComplete = endComplete;
    }

    static CursorText from(CharSequence text, int start, int end, int offset, boolean endComplete)
    {
      if (text == null || start != end || start < 0 || start > text.length())
        return null;
      return new CursorText(text, start, offset, endComplete);
    }

    CzechAccent previous_letter()
    {
      return CzechAccent.precedingLetter(text, cursor);
    }
  }

  static ExtractedTextRequest _move_cursor_req = null;

  /** Query the cursor position. The extracted text is empty. Returns [null] if
      the editor doesn't support this operation. */
  static ExtractedText get_cursor_pos(InputConnection conn)
  {
    if (_move_cursor_req == null)
    {
      _move_cursor_req = new ExtractedTextRequest();
      _move_cursor_req.hintMaxChars = 0;
    }
    return conn.getExtractedText(_move_cursor_req, 0);
  }

  /** [r] might be negative, in which case the direction is reversed. */
  void handle_slider(KeyValue.Slider s, int r, boolean key_down)
  {
    switch (s)
    {
      case Cursor_left: move_cursor(-r); break;
      case Cursor_right: move_cursor(r); break;
      case Cursor_up: move_cursor_vertical(-r); break;
      case Cursor_down: move_cursor_vertical(r); break;
      case Selection_cursor_left: move_cursor_sel(r, true, key_down); break;
      case Selection_cursor_right: move_cursor_sel(r, false, key_down); break;
    }
  }

  void handle_stateful(KeyValue.Stateful st)
  {
    switch (st)
    {
      case Complete_first:
      case Complete_second:
      case Complete_third:
      case Complete_emoji:
        suggestion_entered(st.toString());
        break;
    }
  }

  /** Move the cursor right or left, if possible without sending key events.
      Unlike arrow keys, the selection is not removed even if shift is not on.
      Falls back to sending arrow keys events if the editor do not support
      moving the cursor or a modifier other than shift is pressed. */
  void move_cursor(int d)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    ExtractedText et = get_cursor_pos(conn);
    if (et != null && can_set_selection(conn))
    {
      int sel_start = et.selectionStart;
      int sel_end = et.selectionEnd;
      // Continue expanding the selection even if shift is not pressed
      if (sel_end != sel_start)
      {
        sel_end += d;
        if (sel_end == sel_start) // Avoid making the selection empty
          sel_end += d;
      }
      else
      {
        sel_end += d;
        // Leave 'sel_start' where it is if shift is pressed
        if ((_meta_state & KeyEvent.META_SHIFT_ON) == 0)
          sel_start = sel_end;
      }
      if (conn.setSelection(sel_start, sel_end))
      {
        _typedword.refresh_current_word();
        schedule_accent_label_refresh();
        return;
      }
    }
    move_cursor_fallback(d);
  }

  /** Move one of the two side of a selection. If [sel_left] is true, the left
      position is moved, otherwise the right position is moved. */
  void move_cursor_sel(int d, boolean sel_left, boolean key_down)
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    ExtractedText et = get_cursor_pos(conn);
    if (et != null && can_set_selection(conn))
    {
      int sel_start = et.selectionStart;
      int sel_end = et.selectionEnd;
      // Reorder the selection when the slider has just been pressed. The
      // selection might have been reversed if one end crossed the other end
      // with a previous slider.
      if (key_down && sel_start > sel_end)
      {
        sel_start = et.selectionEnd;
        sel_end = et.selectionStart;
      }
      do
      {
        if (sel_left)
          sel_start += d;
        else
          sel_end += d;
        // Move the cursor twice if moving it once would make the selection
        // empty and stop selection mode.
      } while (sel_start == sel_end);
      if (conn.setSelection(sel_start, sel_end))
      {
        _typedword.refresh_current_word();
        schedule_accent_label_refresh();
        return;
      }
    }
    move_cursor_fallback(d);
  }

  /** Returns whether the selection can be set using [conn.setSelection()].
      This can happen on Termux or when system modifiers are activated for
      example. */
  boolean can_set_selection(InputConnection conn)
  {
    return !_move_cursor_force_fallback && !has_system_modifiers();
  }

  private boolean has_system_modifiers()
  {
    final int system_mods =
      KeyEvent.META_CTRL_ON | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON;
    return (_meta_state & system_mods) != 0;
  }

  void move_cursor_fallback(int d)
  {
    if (d < 0)
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_LEFT, -d);
    else
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_RIGHT, d);
  }

  /** Move the cursor up and down. This sends UP and DOWN key events that might
      make the focus exit the text box. */
  void move_cursor_vertical(int d)
  {
    if (d < 0)
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_UP, -d);
    else
      send_key_down_up_repeat(KeyEvent.KEYCODE_DPAD_DOWN, d);
  }

  void evaluate_macro(KeyValue[] keys)
  {
    if (keys.length == 0)
      return;
    // Ignore modifiers that are activated at the time the macro is evaluated
    mods_changed(Pointers.Modifiers.EMPTY);
    evaluate_macro_loop(keys, 0, Pointers.Modifiers.EMPTY, _autocap.pause());
  }

  /** Evaluate the macro asynchronously to make sure event are processed in the
      right order. */
  void evaluate_macro_loop(final KeyValue[] keys, int i, Pointers.Modifiers mods, final boolean autocap_paused)
  {
    boolean should_delay = false;
    KeyValue kv = KeyModifier.modify_no_modmap(keys[i], mods);
    if (kv != null)
    {
      if (kv.hasFlagsAny(KeyValue.FLAG_LATCH))
      {
        // Non-special latchable keys clear latched modifiers
        if (!kv.hasFlagsAny(KeyValue.FLAG_SPECIAL))
          mods = Pointers.Modifiers.EMPTY;
        mods = mods.with_extra_mod(kv);
      }
      else
      {
        key_down(kv, false);
        key_up(kv, mods);
        mods = Pointers.Modifiers.EMPTY;
      }
      should_delay = wait_after_macro_key(kv);
    }
    i++;
    if (i >= keys.length) // Stop looping
    {
      _autocap.unpause(autocap_paused);
    }
    else if (should_delay)
    {
      // Add a delay before sending the next key to avoid race conditions
      // causing keys to be handled in the wrong order. Notably, KeyEvent keys
      // handling is scheduled differently than the other edit functions.
      final int i_ = i;
      final Pointers.Modifiers mods_ = mods;
      _recv.getHandler().postDelayed(new Runnable() {
        public void run()
        {
          evaluate_macro_loop(keys, i_, mods_, autocap_paused);
        }
      }, 1000/30);
    }
    else
      evaluate_macro_loop(keys, i, mods, autocap_paused);
  }

  boolean wait_after_macro_key(KeyValue kv)
  {
    switch (kv.getKind())
    {
      case Keyevent:
      case Editing:
      case Event:
        return true;
      case Slider:
        return _move_cursor_force_fallback;
      default:
        return false;
    }
  }

  /** Repeat calls to [send_key_down_up]. */
  void send_key_down_up_repeat(int event_code, int repeat)
  {
    while (repeat-- > 0)
      send_key_down_up(event_code);
  }

  void cancel_selection()
  {
    InputConnection conn = _recv.getCurrentInputConnection();
    if (conn == null)
      return;
    ExtractedText et = get_cursor_pos(conn);
    if (et == null) return;
    final int curs = et.selectionStart;
    // Notify the receiver as Android's [onUpdateSelection] is not triggered.
    if (conn.setSelection(curs, curs))
    {
      _recv.selection_state_changed(false);
      _typedword.delayed_refresh();
      schedule_accent_label_refresh();
    }
  }

  private static final class AutoCorrectionUndo
  {
    final String original;
    final String correction;
    final int start;
    final int cursor;

    AutoCorrectionUndo(WordTarget target, String correction)
    {
      original = target.word;
      this.correction = correction;
      start = target.start;
      cursor = target.start + correction.length() + 1;
    }

    boolean matches(WordTarget target)
    {
      return target != null && target.start == start && target.word.equals(correction);
    }
  }

  private boolean try_text_replacement(String separator)
  {
    if (!_config.editor_config.allow_text_replacements || has_system_modifiers()
        || !TextReplacementEdit.isSeparator(separator))
      return false;
    Map<String, TextReplacements.Replacement> replacements = TextReplacements.load(_context);
    if (replacements.isEmpty())
      return false;

    InputConnection conn = _recv.getCurrentInputConnection();
    int before = TextReplacements.MAX_SHORTCUT_LENGTH + 2;
    CursorText context = conn == null ? null : read_cursor_text(conn, before, 2);
    if (context == null)
      return false;
    int start = Math.max(0, context.cursor - before);
    int end = Math.min(context.text.length(), context.cursor + 2);
    TextReplacementEdit edit = TextReplacementEdit.find(replacements, separator,
        context.text.subSequence(start, end), context.offset + start, context.cursor - start,
        context.endComplete && end == context.text.length());
    if (edit == null || !replace_text_before_caret(conn, edit.shortcut, edit.inserted,
          _composing_start >= 0))
      return false;

    _composing_start = -1;
    _composing_end = -1;
    _autoUndo = null;
    _undoOnBackspace = false;
    _replacementUndo = edit;
    _autocap.typed(edit.separator);
    refresh_after_replacement();
    return true;
  }

  private boolean replacement_at_caret(InputConnection conn, TextReplacementEdit edit)
  {
    CursorText context = conn == null ? null : read_cursor_text(conn, edit.inserted.length(), 1);
    return context != null && edit.matches(context.text, context.offset, context.cursor);
  }

  private boolean undo_text_replacement()
  {
    TextReplacementEdit undo = _replacementUndo;
    _replacementUndo = null;
    InputConnection conn = _recv.getCurrentInputConnection();
    if (has_system_modifiers() || !replacement_at_caret(conn, undo)
        || !replace_text_before_caret(conn, undo.inserted, undo.restored, _composing_start >= 0))
      return false;
    _composing_start = -1;
    _composing_end = -1;
    refresh_after_replacement();
    return true;
  }

  void handle_space_bar()
  {
    if (try_text_replacement(" "))
      return;
    if (_config.space_bar_auto_complete && _suggestions.target != null)
    {
      WordTarget target = _typedword.validate(_suggestions.target);
      String correction = target == null ? null : _suggestions.autocorrection(target);
      if (correction != null && target.cursor == target.end
          && replace_target(target, correction + " "))
      {
        _autoUndo = new AutoCorrectionUndo(target, correction);
        _undoOnBackspace = true;
        _autocap.typed(" ");
        refresh_after_replacement();
        return;
      }
    }
    send_text(" ");
  }

  /** Undo an immediate replacement or autocorrection before deleting a character. */
  void handle_backspace()
  {
    if (_replacementUndo != null && undo_text_replacement())
      return;
    if (_undoOnBackspace && _autoUndo != null)
    {
      _undoOnBackspace = false;
      WordTarget target = _typedword.validate(_typedword.target());
      if (_autoUndo.matches(target) && target.cursor == _autoUndo.cursor
          && replace_target(target, _autoUndo.original))
      {
        _autoUndo = null;
        refresh_after_replacement();
        return;
      }
    }
    send_key_down_up(KeyEvent.KEYCODE_DEL);
  }

  public static interface IReceiver extends Suggestions.Callback
  {
    public void handle_event_key(KeyValue.Event ev);
    public void set_shift_state(boolean state, boolean lock);
    public void set_compose_pending(boolean pending);
    public void selection_state_changed(boolean selection_is_ongoing);
    public void sentence_context_changed();
    public default void before_manual_edit() {}
    public boolean shows_previous_accent_key();
    public void set_previous_accent_ring(boolean ring);
    public InputConnection getCurrentInputConnection();
    public Handler getHandler();
  }

  class Autocapitalisation_callback implements Autocapitalisation.Callback
  {
    @Override
    public void update_shift_state(boolean should_enable, boolean should_disable)
    {
      if (should_enable)
        _recv.set_shift_state(true, false);
      else if (should_disable)
        _recv.set_shift_state(false, false);
    }
  }
}
