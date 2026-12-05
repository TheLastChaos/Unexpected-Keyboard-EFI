package juloo.keyboard2;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build.VERSION;
import android.os.UserManager;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** The private dictionary of explicit shortcuts and their replacement phrases. */
final class TextReplacements
{
  static final int MAX_SHORTCUT_LENGTH = 64;
  static final int MAX_PHRASE_LENGTH = 2048;
  // A colon cannot occur in a valid shortcut. Existing phrase keys stay intact.
  private static final String DISABLED_PREFIX = "disabled:";
  private static final String SPACE_OVERRIDE_PREFIX = "space:";
  private static final String DEFAULT_SPACE_KEY = "default:space";

  enum SpaceMode { DEFAULT, ADD, OMIT }

  static final class Replacement
  {
    final String phrase;
    final boolean appendSpace;

    Replacement(String phrase, boolean appendSpace)
    {
      this.phrase = phrase;
      this.appendSpace = appendSpace;
    }
  }

  private TextReplacements() {}

  static SharedPreferences preferences(Context context)
  {
    Context app = context.getApplicationContext();
    if (VERSION.SDK_INT >= 24)
    {
      UserManager manager = app.getSystemService(UserManager.class);
      if (app.isDeviceProtectedStorage() || (manager != null && !manager.isUserUnlocked()))
        return null;
    }
    // User-entered phrases stay outside the keyboard's direct-boot preferences.
    return app.getSharedPreferences("text_replacements", Context.MODE_PRIVATE);
  }

  static Map<String, Replacement> load(Context context)
  {
    SharedPreferences prefs = preferences(context);
    return prefs == null ? Collections.emptyMap() : load(prefs, false);
  }

  static Map<String, Replacement> load(SharedPreferences prefs, boolean includeDisabled)
  {
    Map<String, ?> stored = prefs.getAll();
    boolean defaultSpace = !Boolean.FALSE.equals(stored.get(DEFAULT_SPACE_KEY));
    Map<String, Replacement> replacements = new TreeMap<>();
    for (Map.Entry<String, ?> entry : stored.entrySet())
    {
      String shortcut = entry.getKey();
      if (entry.getValue() instanceof String
          && (includeDisabled || !Boolean.TRUE.equals(stored.get(DISABLED_PREFIX + shortcut))))
      {
        Object override = stored.get(SPACE_OVERRIDE_PREFIX + shortcut);
        boolean appendSpace = override instanceof Boolean ? (Boolean)override : defaultSpace;
        replacements.put(shortcut, new Replacement((String)entry.getValue(), appendSpace));
      }
    }
    return replacements;
  }

  static boolean defaultAppendSpace(SharedPreferences prefs)
  {
    return prefs.getBoolean(DEFAULT_SPACE_KEY, true);
  }

  static void setDefaultAppendSpace(SharedPreferences prefs, boolean appendSpace)
  {
    prefs.edit().putBoolean(DEFAULT_SPACE_KEY, appendSpace).apply();
  }

  static SpaceMode spaceMode(SharedPreferences prefs, String shortcut)
  {
    Object override = prefs.getAll().get(SPACE_OVERRIDE_PREFIX + shortcut);
    if (Boolean.TRUE.equals(override))
      return SpaceMode.ADD;
    if (Boolean.FALSE.equals(override))
      return SpaceMode.OMIT;
    return SpaceMode.DEFAULT;
  }

  static boolean isEnabled(SharedPreferences prefs, String shortcut)
  {
    return !prefs.getBoolean(DISABLED_PREFIX + shortcut, false);
  }

  static void save(SharedPreferences prefs, String previousShortcut, String shortcut,
      String phrase, boolean enabled, SpaceMode spaceMode)
  {
    SharedPreferences.Editor edit = prefs.edit();
    if (previousShortcut != null && !shortcut.equals(previousShortcut))
      removeEntry(edit, previousShortcut);
    edit.putString(shortcut, phrase);
    if (enabled)
      edit.remove(DISABLED_PREFIX + shortcut);
    else
      edit.putBoolean(DISABLED_PREFIX + shortcut, true);
    if (spaceMode == SpaceMode.DEFAULT)
      edit.remove(SPACE_OVERRIDE_PREFIX + shortcut);
    else
      edit.putBoolean(SPACE_OVERRIDE_PREFIX + shortcut, spaceMode == SpaceMode.ADD);
    edit.apply();
  }

  static void delete(SharedPreferences prefs, String shortcut)
  {
    removeEntry(prefs.edit(), shortcut).apply();
  }

  private static SharedPreferences.Editor removeEntry(SharedPreferences.Editor edit, String shortcut)
  {
    return edit.remove(shortcut).remove(DISABLED_PREFIX + shortcut)
      .remove(SPACE_OVERRIDE_PREFIX + shortcut);
  }

  static boolean validShortcut(String shortcut)
  {
    if (shortcut.length() > MAX_SHORTCUT_LENGTH)
      return false;
    WordTarget target = WordTarget.find(shortcut, 0, shortcut.length(), true, false);
    return target != null && target.word.equals(shortcut);
  }

  static boolean validPhrase(String phrase)
  {
    if (phrase.length() > MAX_PHRASE_LENGTH)
      return false;
    for (int i = 0; i < phrase.length();)
    {
      int cp = phrase.codePointAt(i);
      if (!Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
        return true;
      i += Character.charCount(cp);
    }
    return false;
  }
}
