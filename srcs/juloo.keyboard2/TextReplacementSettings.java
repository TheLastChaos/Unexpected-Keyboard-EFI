package juloo.keyboard2;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.preference.CheckBoxPreference;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Spinner;
import java.util.Map;

/** Displays and edits the user's text replacements on their own settings screen. */
final class TextReplacementSettings
{
  private final SettingsActivity _activity;
  private final PreferenceCategory _entries;
  private final SharedPreferences _prefs;

  TextReplacementSettings(SettingsActivity activity)
  {
    _activity = activity;
    _entries = (PreferenceCategory)activity.findPreference("text_replacement_entries");
    _prefs = TextReplacements.preferences(activity);
    if (_prefs == null)
    {
      activity.findPreference("text_replacements_screen").setEnabled(false);
      return;
    }
    CheckBoxPreference defaultSpace =
        (CheckBoxPreference)activity.findPreference("text_replacement_default_space");
    defaultSpace.setChecked(TextReplacements.defaultAppendSpace(_prefs));
    defaultSpace.setOnPreferenceChangeListener((pref, value) -> {
      TextReplacements.setDefaultAppendSpace(_prefs, (Boolean)value);
      return true;
    });
    activity.findPreference("text_replacement_add").setOnPreferenceClickListener(pref -> {
      edit(null, "");
      return true;
    });
    refresh();
  }

  private void refresh()
  {
    // The parent and nested PreferenceScreen adapters can both observe the screen
    // itself. Only the nested adapter observes the dedicated entries category.
    _entries.removeAll();
    Map<String, TextReplacements.Replacement> replacements = TextReplacements.load(_prefs, true);
    if (replacements.isEmpty())
    {
      Preference empty = new Preference(_activity);
      empty.setTitle(R.string.text_replacement_empty);
      empty.setSelectable(false);
      _entries.addPreference(empty);
      return;
    }

    for (Map.Entry<String, TextReplacements.Replacement> entry : replacements.entrySet())
    {
      String shortcut = entry.getKey();
      String phrase = entry.getValue().phrase;
      Preference replacement = new Preference(_activity);
      replacement.setTitle(shortcut);
      String preview = phrase.replace('\r', ' ').replace('\n', ' ');
      if (preview.codePointCount(0, preview.length()) > 96)
        preview = preview.substring(0, preview.offsetByCodePoints(0, 96)) + "…";
      if (!TextReplacements.isEnabled(_prefs, shortcut))
        preview = _activity.getString(R.string.text_replacement_disabled_preview, preview);
      replacement.setSummary(preview);
      replacement.setOnPreferenceClickListener(pref -> {
        edit(shortcut, phrase);
        return true;
      });
      _entries.addPreference(replacement);
    }
  }

  private static int spaceModeLabel(TextReplacements.SpaceMode mode)
  {
    switch (mode)
    {
      case ADD: return R.string.text_replacement_space_add;
      case OMIT: return R.string.text_replacement_space_omit;
      default: return R.string.text_replacement_space_use_default;
    }
  }

  private void edit(String oldShortcut, String oldPhrase)
  {
    View fields = _activity.getLayoutInflater().inflate(R.layout.dialog_text_replacement, null);
    EditText shortcut = fields.findViewById(R.id.replacement_shortcut);
    EditText phrase = fields.findViewById(R.id.replacement_phrase);
    CheckBox enabled = fields.findViewById(R.id.replacement_enabled);
    Spinner space = fields.findViewById(R.id.replacement_space_mode);
    shortcut.setText(oldShortcut);
    phrase.setText(oldPhrase);
    enabled.setChecked(oldShortcut == null || TextReplacements.isEnabled(_prefs, oldShortcut));

    TextReplacements.SpaceMode[] spaceModes = TextReplacements.SpaceMode.values();
    ArrayAdapter<CharSequence> labels =
        new ArrayAdapter<>(_activity, android.R.layout.simple_spinner_item);
    for (TextReplacements.SpaceMode mode : spaceModes)
      labels.add(_activity.getText(spaceModeLabel(mode)));
    labels.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    space.setAdapter(labels);
    TextReplacements.SpaceMode selectedSpace = oldShortcut == null
        ? TextReplacements.SpaceMode.DEFAULT : TextReplacements.spaceMode(_prefs, oldShortcut);
    space.setSelection(selectedSpace.ordinal());

    AlertDialog.Builder builder = new AlertDialog.Builder(_activity)
        .setTitle(oldShortcut == null ? R.string.text_replacement_add : R.string.text_replacement_edit)
        .setView(fields)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(R.string.text_replacement_save, null);
    if (oldShortcut != null)
      builder.setNeutralButton(R.string.text_replacement_delete, (dialog, button) -> {
        TextReplacements.delete(_prefs, oldShortcut);
        refresh();
      });
    AlertDialog dialog = builder.create();
    dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(v -> {
          String key = shortcut.getText().toString().trim();
          String value = phrase.getText().toString();
          if (!TextReplacements.validShortcut(key))
          {
            shortcut.setError(_activity.getString(R.string.text_replacement_invalid_shortcut,
                TextReplacements.MAX_SHORTCUT_LENGTH));
            shortcut.requestFocus();
            return;
          }
          if (!key.equals(oldShortcut) && _prefs.contains(key))
          {
            shortcut.setError(_activity.getString(R.string.text_replacement_duplicate));
            shortcut.requestFocus();
            return;
          }
          if (!TextReplacements.validPhrase(value))
          {
            phrase.setError(_activity.getString(R.string.text_replacement_invalid_phrase,
                TextReplacements.MAX_PHRASE_LENGTH));
            phrase.requestFocus();
            return;
          }
          TextReplacements.save(_prefs, oldShortcut, key, value, enabled.isChecked(),
              spaceModes[space.getSelectedItemPosition()]);
          refresh();
          dialog.dismiss();
        }));
    dialog.show();
  }
}
