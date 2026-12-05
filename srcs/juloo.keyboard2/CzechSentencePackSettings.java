package juloo.keyboard2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import juloo.keyboard2.sentence.CzechModelPack;

/** Explicit, language-specific model installation from Settings. */
final class CzechSentencePackSettings
{
  private static final int OPEN_CZECH_PACK = 7401;
  private static final int OPEN_ENGLISH_PACK = 7402;
  // Keep the original preference key so existing Czech installations stay enabled.
  private static final String ENABLED_KEY = "czech_sentence_correction";
  private static final Handler MAIN = new Handler(Looper.getMainLooper());
  private static final ExecutorService INSTALLER = Executors.newSingleThreadExecutor();
  // Accessed on the UI thread, so a rotated Settings activity sees the active install.
  private static CzechSentencePackSettings _visible;
  private static String _installingLanguage;

  private final SettingsActivity _activity;
  private final CheckBoxPreference _enabled;
  private final PackPreferences[] _packs;

  CzechSentencePackSettings(SettingsActivity activity)
  {
    _activity = activity;
    _enabled = (CheckBoxPreference)activity.findPreference(ENABLED_KEY);
    _enabled.setOnPreferenceChangeListener((pref, value) -> {
      publish_enabled(_activity, Boolean.TRUE.equals(value));
      return true;
    });
    _packs = new PackPreferences[]{
        new PackPreferences("cs", OPEN_CZECH_PACK),
        new PackPreferences("en", OPEN_ENGLISH_PACK)
    };
    refresh();
  }

  void onStart()
  {
    _visible = this;
    refresh();
  }

  void onStop()
  {
    if (_visible == this)
      _visible = null;
  }

  boolean onActivityResult(int requestCode, int resultCode, Intent data)
  {
    for (PackPreferences pack : _packs)
    {
      if (requestCode == pack.openRequest)
      {
        if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null)
          import_local_pack(pack.language, data.getData());
        return true;
      }
    }
    return false;
  }

  private void refresh()
  {
    boolean hasPack = false;
    for (PackPreferences pack : _packs)
      hasPack |= pack.refresh();
    _enabled.setEnabled(hasPack);
    _enabled.setChecked(_activity.getPreferenceManager().getSharedPreferences()
        .getBoolean(ENABLED_KEY, false));
    _enabled.setSummary(hasPack ? R.string.czech_sentence_settings_enabled_summary
        : R.string.czech_sentence_settings_needs_pack);
  }

  private void pick_local_pack(int openRequest)
  {
    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*");
    try
    {
      _activity.startActivityForResult(pick, openRequest);
    }
    catch (ActivityNotFoundException ignored)
    {
      Toast.makeText(_activity, R.string.czech_sentence_pack_no_picker, Toast.LENGTH_LONG).show();
    }
  }

  private void import_local_pack(String language, Uri localFile)
  {
    install(language, context -> {
      try (InputStream stream = context.getContentResolver().openInputStream(localFile))
      {
        if (stream == null)
          throw new IOException("Cannot open selected pack");
        CzechModelPack.install(context, language, stream);
      }
    }, R.string.czech_sentence_pack_import_failed);
  }

  private void ask_for_download(String language)
  {
    if (_installingLanguage != null || CzechModelPack.installed(_activity, language) != null)
      return;
    LinearLayout fields = new LinearLayout(_activity);
    fields.setOrientation(LinearLayout.VERTICAL);
    int padding = Math.round(24 * _activity.getResources().getDisplayMetrics().density);
    fields.setPadding(padding, 0, padding, 0);

    EditText address = pack_field(R.string.czech_sentence_pack_url,
        InputType.TYPE_TEXT_VARIATION_URI);
    fields.addView(address, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    EditText checksum = pack_field(R.string.czech_sentence_pack_checksum,
        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    fields.addView(checksum, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);

    AlertDialog dialog = new AlertDialog.Builder(_activity)
        .setTitle(R.string.czech_sentence_pack_download)
        .setMessage(R.string.czech_sentence_pack_checksum_help)
        .setView(fields)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.czech_sentence_pack_download_button, null)
        .create();
    dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(v -> {
          String url = address.getText().toString().trim();
          String sha256 = checksum.getText().toString().trim();
          if (!is_https_url(url))
          {
            address.setError(_activity.getString(R.string.czech_sentence_pack_url_invalid));
            return;
          }
          if (!sha256.matches("[0-9a-fA-F]{64}"))
          {
            checksum.setError(_activity.getString(R.string.czech_sentence_pack_checksum_invalid));
            return;
          }
          dialog.dismiss();
          install(language, context -> CzechModelPack.install(context, language, url, sha256),
              R.string.czech_sentence_pack_install_failed);
        }));
    dialog.show();
  }

  private EditText pack_field(int hint, int variation)
  {
    EditText field = new EditText(_activity);
    field.setSingleLine(true);
    field.setHint(hint);
    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | variation);
    return field;
  }

  private static boolean is_https_url(String address)
  {
    try
    {
      URI uri = new URI(address);
      return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
        && uri.getUserInfo() == null;
    }
    catch (URISyntaxException ignored)
    {
      return false;
    }
  }

  private void install(String language, InstallPack operation, int failureMessage)
  {
    if (_installingLanguage != null)
      return;
    _installingLanguage = language;
    refresh();
    Context app = _activity.getApplicationContext();
    INSTALLER.execute(() -> {
      int message;
      try
      {
        operation.run(app);
        message = R.string.czech_sentence_pack_install_success;
      }
      catch (Exception ignored)
      {
        message = failureMessage;
      }
      final int result = message;
      MAIN.post(() -> {
        _installingLanguage = null;
        if (result == R.string.czech_sentence_pack_install_success)
        {
          PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(ENABLED_KEY, true).apply();
          publish_enabled(app, true);
        }
        if (_visible != null)
          _visible.refresh();
        Toast.makeText(app, result, Toast.LENGTH_LONG).show();
      });
    });
  }

  private static void publish_enabled(Context context, boolean enabled)
  {
    DirectBootAwarePreferences.get_shared_preferences(context).edit()
      .putBoolean(ENABLED_KEY, enabled).apply();
  }

  private final class PackPreferences
  {
    final String language;
    final int openRequest;
    final Preference screen;
    final Preference download;
    final Preference importFile;

    PackPreferences(String language, int openRequest)
    {
      this.language = language;
      this.openRequest = openRequest;
      String key = "sentence_pack_" + language;
      screen = _activity.findPreference(key);
      download = _activity.findPreference(key + "_download");
      importFile = _activity.findPreference(key + "_import");
      download.setOnPreferenceClickListener(pref -> {
        ask_for_download(language);
        return true;
      });
      importFile.setOnPreferenceClickListener(pref -> {
        pick_local_pack(openRequest);
        return true;
      });
    }

    boolean refresh()
    {
      boolean installed = CzechModelPack.installed(_activity, language) != null;
      boolean canInstall = _installingLanguage == null && !installed;
      screen.setSummary(language.equals(_installingLanguage) ? R.string.czech_sentence_pack_installing
          : installed ? R.string.czech_sentence_pack_installed : R.string.sentence_pack_not_installed);
      download.setEnabled(canInstall);
      importFile.setEnabled(canInstall);
      return installed;
    }
  }

  private interface InstallPack
  {
    void run(Context context) throws IOException;
  }
}
