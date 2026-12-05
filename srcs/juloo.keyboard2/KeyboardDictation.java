package juloo.keyboard2;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayDeque;

/** Owns the microphone only for the lifetime of a visible input view. */
final class KeyboardDictation
{
  private final Keyboard2 keyboard;
  private final Runnable textChanged;
  private Active active;
  private View controls;
  private Button button, heard;
  private final ArrayDeque<DictationEditor.Pending> pending = new ArrayDeque<>();
  private AlertDialog review;

  KeyboardDictation(Keyboard2 keyboard, Runnable textChanged)
  {
    this.keyboard = keyboard;
    this.textChanged = textChanged;
  }

  static boolean enabled()
  {
    return Build.VERSION.SDK_INT >= 24 && Config.globalPrefs().getBoolean(SpeechModelPack.ENABLED_KEY, false);
  }

  void attach(View controls)
  {
    this.controls = controls;
    button = controls.findViewById(R.id.dictation_status);
    heard = controls.findViewById(R.id.dictation_pending);
    button.setOnClickListener(v -> toggle());
    heard.setOnClickListener(v -> {
      DictationEditor.Pending phrase = pending.peek();
      android.text.Layout layout = heard.getLayout();
      if (phrase != null && !phrase.review && layout != null && layout.getLineCount() == 1
          && layout.getEllipsisCount(0) == 0)
        insertPhrase(phrase);
      else
        reviewPhrase();
    });
    heard.setOnLongClickListener(v -> { reviewPhrase(); return true; });
    refreshButton();
  }

  void toggle()
  {
    if (active != null)
    {
      if (active.label != R.string.dictation_listening)
        cancel();
      else
      {
        active.label = R.string.dictation_finishing;
        refreshButton();
        active.session.stop();
      }
      return;
    }
    InputConnection connection = keyboard.getCurrentInputConnection();
    if (connection == null || !Config.globalConfig().editor_config.allow_text_replacements)
    {
      Toast.makeText(keyboard, R.string.dictation_field_unavailable, Toast.LENGTH_SHORT).show();
      return;
    }
    File pack = keyboard.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        == PackageManager.PERMISSION_GRANTED ? SpeechModelPack.acquireInstalled(keyboard) : null;
    if (pack == null)
    {
      Toast.makeText(keyboard, R.string.dictation_setup_needed, Toast.LENGTH_LONG).show();
      keyboard.start_activity(SettingsActivity.class);
      return;
    }
    active = new Active(connection, pack);
    refreshButton();
    active.session.start();
  }

  void beforeEdit()
  {
    if (active != null)
    {
      active.session.manualEdit();
      active.editor.beforeManualEdit();
    }
  }

  void selectionChanged(int start, int end)
  {
    if (active != null && active.editor.selectionChanged(start, end))
      active.session.manualEdit();
  }

  void cancel()
  {
    Active previous = active;
    active = null;
    if (previous != null)
    {
      previous.session.cancel();
      previous.editor.close();
    }
    if (review != null)
      review.dismiss();
    pending.clear();
    refreshButton();
  }

  void inputStarted(EditorInfo info, boolean restarting)
  {
    InputConnection connection = keyboard.getCurrentInputConnection();
    boolean eligible = EditorConfig.supportsTextReplacements(info.inputType, info.imeOptions,
        EditorConfig.shouldUseCursorFallback(info.inputType, info.packageName));
    if (!restarting || connection == null || !eligible)
      cancel();
    else if (active != null && active.connection != connection)
    {
      // Android can replace the connection to the same field during an edit.
      active.session.manualEdit();
      active.editor.reconnect(connection);
      active.connection = connection;
    }
  }

  private void refreshButton()
  {
    if (controls == null)
      return;
    controls.setVisibility(active == null && pending.isEmpty() ? View.GONE : View.VISIBLE);
    button.setVisibility(active == null ? View.GONE : View.VISIBLE);
    if (active != null)
      button.setText(active.label);
    heard.setVisibility(pending.isEmpty() ? View.GONE : View.VISIBLE);
    if (!pending.isEmpty())
      heard.setText(keyboard.getString(R.string.dictation_pending, pending.element().text));
  }

  private void insertPhrase(DictationEditor.Pending phrase)
  {
    InputConnection connection = keyboard.getCurrentInputConnection();
    if (phrase != pending.peek() || connection == null)
      return;
    beforeEdit();
    if (new DictationEditor(connection).insertPending(phrase.text))
    {
      pending.remove();
      textChanged.run();
      refreshButton();
    }
    else
      Toast.makeText(keyboard, R.string.dictation_field_unavailable, Toast.LENGTH_SHORT).show();
  }

  private void reviewPhrase()
  {
    DictationEditor.Pending phrase = pending.peek();
    if (phrase == null || review != null)
      return;
    String message = phrase.review
        ? keyboard.getString(R.string.dictation_review_overlap) + "\n\n" + phrase.text : phrase.text;
    review = new AlertDialog.Builder(keyboard)
        .setTitle(R.string.dictation_review)
        .setMessage(message)
        .setPositiveButton(R.string.dictation_insert, (dialog, which) -> insertPhrase(phrase))
        .setNeutralButton(R.string.dictation_discard, (dialog, which) -> {
          if (phrase == pending.peek())
            pending.remove();
          refreshButton();
        })
        .setNegativeButton(android.R.string.cancel, null)
        .create();
    review.setOnDismissListener(dialog -> review = null);
    Utils.show_dialog_on_ime(review, keyboard);
  }

  private final class Active implements LocalDictationSession.Listener
  {
    InputConnection connection;
    final DictationEditor editor;
    final LocalDictationSession session;
    int label = R.string.dictation_starting;

    Active(InputConnection connection, File pack)
    {
      this.connection = connection;
      editor = new DictationEditor(connection);
      session = new LocalDictationSession(pack, this);
    }

    boolean current()
    {
      return active == this && keyboard.getCurrentInputConnection() == connection;
    }

    public void onReady()
    {
      if (current())
      {
        label = R.string.dictation_listening;
        refreshButton();
      }
    }

    public void onSpeechStart(boolean editedSinceSpeechStarted)
    {
      if (current())
        editor.beginPhrase(editedSinceSpeechStarted || !pending.isEmpty());
    }

    public void onTranscript(String text, boolean isFinal)
    {
      if (!current())
        return;
      if (editor.update(text, isFinal))
        textChanged.run();
      if (isFinal)
      {
        DictationEditor.Pending phrase = editor.takePending();
        if (phrase != null)
        {
          pending.add(phrase);
          refreshButton();
        }
      }
    }

    public void onError(String message)
    {
      if (active == this)
      {
        Toast.makeText(keyboard, keyboard.getString(R.string.dictation_failed, message),
            Toast.LENGTH_LONG).show();
        session.cancel();
        onStopped();
      }
    }

    public void onStopped()
    {
      if (active == this)
      {
        active = null;
        editor.close();
        refreshButton();
      }
    }
  }
}
