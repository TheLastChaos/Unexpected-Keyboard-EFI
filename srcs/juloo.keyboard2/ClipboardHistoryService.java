package juloo.keyboard2;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import java.util.List;

public final class ClipboardHistoryService
{
  /** Start listening to clipboard changes. */
  public static void on_startup(Context ctx, ClipboardPasteCallback cb)
  {
    get_service(ctx);
    _paste_callback = cb;
  }

  public static ClipboardHistoryService get_service(Context ctx)
  {
    if (_service == null)
      _service = new ClipboardHistoryService(ctx.getApplicationContext());
    return _service;
  }

  public static void set_history_enabled(boolean enabled)
  {
    Config config = Config.globalConfig();
    config.set_clipboard_history_enabled(enabled);
    refresh_settings(config);
    if (enabled && _service != null)
      _service.add_current_clip();
  }

  static void refresh_settings(Config config)
  {
    if (_service != null)
      _service.apply_settings(config.clipboard_history_enabled ? config.clipboard_history_count : 0,
          config.clipboard_history_duration);
  }

  /** Send the given string to the editor. */
  public static void paste(String clip)
  {
    if (_paste_callback != null)
      _paste_callback.paste_from_clipboard_pane(clip);
  }

  // This is ClipDescription.EXTRA_IS_SENSITIVE, including when apps set the flag before API 33.
  private static final String SENSITIVE_CLIP = "android.content.extra.IS_SENSITIVE";

  private static ClipboardHistoryService _service;
  private static ClipboardPasteCallback _paste_callback;
  private final ClipboardManager _clipboard;
  private final ClipboardHistory _history = new ClipboardHistory();
  private final Handler _main = new Handler(Looper.getMainLooper());
  private final Runnable _expire = this::expire_history;
  private int _limit;
  private int _duration;
  private OnClipboardHistoryChange _listener;

  private ClipboardHistoryService(Context ctx)
  {
    _clipboard = (ClipboardManager)ctx.getSystemService(Context.CLIPBOARD_SERVICE);
    Config config = Config.globalConfig();
    apply_settings(config.clipboard_history_enabled ? config.clipboard_history_count : 0,
        config.clipboard_history_duration);
    _clipboard.addPrimaryClipChangedListener(this::add_current_clip);
  }

  private synchronized void apply_settings(int limit, int duration)
  {
    _limit = limit;
    _duration = duration;
    expire_history();
  }

  public synchronized List<String> clear_expired_and_get_history()
  {
    long now = SystemClock.elapsedRealtime();
    _history.keepRecent(_limit, _duration, now);
    schedule_expiry(now);
    return _history.snapshot();
  }

  public synchronized boolean remove_history_entry(String clip)
  {
    long now = SystemClock.elapsedRealtime();
    boolean expired = _history.keepRecent(_limit, _duration, now);
    boolean removed = _history.remove(clip);
    if (removed)
      clear_system_clip_if_current(clip);
    history_changed(now, expired || removed);
    return removed;
  }

  public synchronized void set_on_clipboard_history_change(OnClipboardHistoryChange listener)
  {
    _listener = listener;
  }

  public synchronized void remove_on_clipboard_history_change(OnClipboardHistoryChange listener)
  {
    if (_listener == listener)
      _listener = null;
  }

  private synchronized void expire_history()
  {
    long now = SystemClock.elapsedRealtime();
    history_changed(now, _history.keepRecent(_limit, _duration, now));
  }

  private void history_changed(long now, boolean changed)
  {
    schedule_expiry(now);
    if (changed && _listener != null)
      _listener.on_clipboard_history_change();
  }

  private void schedule_expiry(long now)
  {
    _main.removeCallbacks(_expire);
    long delay = _history.expiryDelay(_duration, now);
    if (delay >= 0)
      _main.postDelayed(_expire, delay);
  }

  private synchronized void add_current_clip()
  {
    if (_limit == 0)
      return;
    ClipData clip = read_clip();
    if (clip == null || is_sensitive(clip))
      return;

    long now = SystemClock.elapsedRealtime();
    boolean changed = false;
    for (int i = 0; i < clip.getItemCount(); i++)
    {
      CharSequence text = clip.getItemAt(i).getText();
      if (text != null)
        changed |= _history.add(text.toString(), now);
    }
    changed |= _history.keepRecent(_limit, _duration, now);
    history_changed(now, changed);
  }

  private ClipData read_clip()
  {
    // The clipboard can be unavailable while the keyboard is disconnected.
    try { return _clipboard.getPrimaryClip(); }
    catch (RuntimeException e) { return null; }
  }

  private static boolean is_sensitive(ClipData clip)
  {
    if (VERSION.SDK_INT < 24)
      return false;
    PersistableBundle extras = clip.getDescription().getExtras();
    return extras != null && extras.getBoolean(SENSITIVE_CLIP);
  }

  private void clear_system_clip_if_current(String text)
  {
    ClipData clip = read_clip();
    if (clip == null || clip.getItemCount() != 1 || is_sensitive(clip))
      return;
    CharSequence current = clip.getItemAt(0).getText();
    if (current == null || !text.contentEquals(current))
      return;
    try
    {
      if (VERSION.SDK_INT >= 28)
        _clipboard.clearPrimaryClip();
      else
        _clipboard.setText("");
    }
    catch (RuntimeException e) {}
  }

  public interface OnClipboardHistoryChange
  {
    void on_clipboard_history_change();
  }

  public interface ClipboardPasteCallback
  {
    void paste_from_clipboard_pane(String content);
  }
}
