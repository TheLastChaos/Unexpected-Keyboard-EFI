package juloo.keyboard2;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.provider.Settings;
import android.text.InputType;
import android.text.format.Formatter;
import android.widget.EditText;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** In-process install work survives settings rotation without retaining an Activity. */
final class SpeechPackSettings
{
  static final int REQUEST_MIC = 7410;
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static final ExecutorService INSTALLER = Executors.newSingleThreadExecutor();
  private static SpeechPackSettings visible;
  private static ModelTask current;

  private final SettingsActivity activity;
  private final SharedPreferences options;
  private final CheckBoxPreference builtin;
  private final Preference microphone;
  private final Preference preset;
  private final Preference custom;

  SpeechPackSettings(SettingsActivity activity)
  {
    this.activity = activity;
    // Keep a user-supplied URL out of the preferences copied to direct-boot storage.
    options = activity.getSharedPreferences("speech-installer", Context.MODE_PRIVATE);
    builtin = (CheckBoxPreference)activity.findPreference(SpeechModelPack.ENABLED_KEY);
    microphone = activity.findPreference("speech_microphone");
    preset = activity.findPreference("speech_preset_download");
    custom = activity.findPreference("speech_custom_download");
    builtin.setOnPreferenceChangeListener((p, value) -> {
      boolean enabled = Boolean.TRUE.equals(value);
      DirectBootAwarePreferences.get_shared_preferences(activity).edit()
          .putBoolean(SpeechModelPack.ENABLED_KEY, enabled).apply();
      if (enabled)
        requestMicrophone();
      return true;
    });
    microphone.setOnPreferenceClickListener(p -> { requestMicrophone(); return true; });
    custom.setOnPreferenceClickListener(p -> { chooseSource(); return true; });
  }

  void onStart()
  {
    visible = this;
    refresh();
  }

  void onStop()
  {
    if (visible == this)
      visible = null;
  }

  private boolean hasMicrophone()
  {
    return Build.VERSION.SDK_INT >= 23 &&
        activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
  }

  private void requestMicrophone()
  {
    if (Build.VERSION.SDK_INT < 23 || hasMicrophone())
      return;
    if (activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
      new AlertDialog.Builder(activity)
          .setTitle(R.string.speech_microphone)
          .setMessage(R.string.speech_mic_explanation)
          .setNegativeButton(android.R.string.cancel, null)
          .setPositiveButton(R.string.speech_mic_continue, (dialog, button) -> askAndroid())
          .show();
    else if (options.getBoolean("micDenied", false))
      activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
          Uri.fromParts("package", activity.getPackageName(), null)));
    else
      askAndroid();
  }

  private void askAndroid()
  {
    activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
  }

  void onPermissionResult()
  {
    options.edit().putBoolean("micDenied", !hasMicrophone()
        && !activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)).apply();
    refresh();
  }

  private void refresh()
  {
    boolean supported = SpeechModelPack.supported(activity);
    File installedModel = SpeechModelPack.installed(activity);
    String name = SpeechModelPack.installedName(installedModel);
    String installedName = name != null ? name : activity.getString(R.string.speech_engine_generic);
    builtin.setEnabled(supported);
    String summary = activity.getString(R.string.speech_builtin_summary) + "\n";
    if (!supported)
      summary += activity.getString(R.string.speech_unsupported);
    else if (installedModel == null)
      summary += activity.getString(R.string.speech_needs_model);
    else
      summary += activity.getString(R.string.speech_installed, installedName);
    builtin.setSummary(summary);
    boolean allowed = hasMicrophone();
    microphone.setEnabled(supported && !allowed);
    microphone.setSummary(allowed ? R.string.speech_mic_allowed
        : options.getBoolean("micDenied", false) ? R.string.speech_mic_settings : R.string.speech_mic_required);
    preset.setEnabled(supported && (current == null || current.removal == null));
    custom.setEnabled(supported && current == null);
    refreshModelAction(installedModel, installedName);
  }

  private void refreshModelAction(File model, String name)
  {
    if (current != null)
    {
      if (current.removal != null)
      {
        preset.setTitle(R.string.speech_removing);
        preset.setSummary(name);
        preset.setOnPreferenceClickListener(null);
        return;
      }
      preset.setTitle(R.string.speech_cancel_download);
      ModelTask download = current;
      preset.setOnPreferenceClickListener(p -> {
        if (current == download)
        {
          download.cancelled = true;
          refreshProgress();
        }
        return true;
      });
      refreshProgress();
    }
    else if (model == null)
    {
      preset.setTitle(R.string.speech_preset_download);
      preset.setSummary(R.string.speech_preset_summary);
      preset.setOnPreferenceClickListener(p -> { startTask("", null); return true; });
    }
    else
    {
      preset.setTitle(R.string.speech_remove_engine);
      File[] files = model.listFiles();
      if (files == null)
        preset.setSummary(name);
      else
      {
        long bytes = 0;
        for (File file : files)
          bytes += file.length();
        preset.setSummary(activity.getString(R.string.speech_engine_size, name,
            Formatter.formatShortFileSize(activity, bytes)));
      }
      preset.setOnPreferenceClickListener(p -> { confirmRemoval(model, name); return true; });
    }
  }

  private void refreshProgress()
  {
    if (current.cancelled)
      preset.setSummary(R.string.speech_cancelling);
    else if (current.percent == 100)
      preset.setSummary(R.string.speech_verifying);
    else
      preset.setSummary(activity.getString(R.string.speech_downloading, current.percent));
  }

  private void confirmRemoval(File model, String name)
  {
    new AlertDialog.Builder(activity)
        .setTitle(R.string.speech_remove_engine)
        .setMessage(activity.getString(R.string.speech_remove_question, name))
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.speech_delete, (dialog, button) -> startTask(null, model))
        .show();
  }

  private void chooseSource()
  {
    EditText source = new EditText(activity);
    source.setSingleLine(true);
    source.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI
        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    source.setHint(R.string.speech_custom_url);
    source.setText(options.getString("source", ""));
    AlertDialog dialog = new AlertDialog.Builder(activity)
        .setTitle(R.string.speech_custom_download)
        .setMessage(R.string.speech_custom_summary)
        .setView(source)
        .setPositiveButton(R.string.speech_download_button, null)
        .setNegativeButton(android.R.string.cancel, null)
        .create();
    dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(v -> {
          String url = source.getText().toString().trim();
          try { SpeechModelPack.https(new URL(url)); }
          catch (IOException e)
          {
            source.setError(activity.getString(R.string.speech_custom_invalid_url));
            return;
          }
          options.edit().putString("source", url).apply();
          dialog.dismiss();
          startTask(url, null);
        }));
    dialog.show();
  }

  private void startTask(String url, File removal)
  {
    if (current != null)
      return;
    current = new ModelTask(activity.getApplicationContext(), url, removal);
    refresh();
    INSTALLER.execute(current);
  }

  private static final class ModelTask implements Runnable, SpeechModelPack.Progress
  {
    final Context app;
    final String url;
    final File removal;
    volatile boolean cancelled;
    volatile int percent;

    ModelTask(Context app, String url, File removal)
    {
      this.app = app;
      this.url = url;
      this.removal = removal;
    }

    @Override public boolean cancelled() { return cancelled; }

    @Override public void update(int next)
    {
      if (percent == next)
        return;
      percent = next;
      MAIN.post(() -> {
        if (visible != null && current == this)
          visible.refreshProgress();
      });
    }

    @Override public void run()
    {
      String message;
      try
      {
        if (removal != null)
        {
          SpeechModelPack.remove(app, removal);
          message = app.getString(R.string.speech_removed);
        }
        else
        {
          SpeechModelPack.install(app, url, this);
          message = app.getString(R.string.speech_installed_toast);
        }
      }
      catch (Exception | OutOfMemoryError | LinkageError e)
      {
        message = app.getString(removal == null ? R.string.speech_download_failed : R.string.speech_remove_failed,
            e.getLocalizedMessage() == null ? e.getClass().getSimpleName() : e.getLocalizedMessage());
      }
      final String result = message;
      MAIN.post(() -> {
        current = null;
        if (visible != null)
          visible.refresh();
        if (!cancelled)
          Toast.makeText(app, result, Toast.LENGTH_LONG).show();
      });
    }
  }
}
