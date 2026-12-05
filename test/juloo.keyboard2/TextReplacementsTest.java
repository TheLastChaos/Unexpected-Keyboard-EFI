package juloo.keyboard2;

import android.content.SharedPreferences;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import juloo.keyboard2.TextReplacements.SpaceMode;
import org.junit.Test;
import static org.junit.Assert.*;

public class TextReplacementsTest
{
  @Test
  public void existingSavedPhrasesAppearAndStayEnabled()
  {
    SharedPreferences prefs = preferences(Collections.singletonMap("omw", "On my way!"));
    assertEquals("On my way!", TextReplacements.load(prefs, true).get("omw").phrase);
    assertEquals("On my way!", TextReplacements.load(prefs, false).get("omw").phrase);
    assertTrue(TextReplacements.load(prefs, false).get("omw").appendSpace);
    assertEquals(SpaceMode.DEFAULT, TextReplacements.spaceMode(prefs, "omw"));
    assertTrue(TextReplacements.isEnabled(prefs, "omw"));
  }

  @Test
  public void disabledPhraseStaysVisibleAndCanBeEnabledAgain()
  {
    SharedPreferences prefs = preferences(Collections.emptyMap());
    TextReplacements.save(prefs, null, "adr", "123 Main Street", true, SpaceMode.DEFAULT);
    assertEquals("123 Main Street", TextReplacements.load(prefs, true).get("adr").phrase);

    TextReplacements.save(prefs, "adr", "adr", "123 Main Street", false, SpaceMode.DEFAULT);
    assertFalse(TextReplacements.isEnabled(prefs, "adr"));
    assertEquals("123 Main Street", TextReplacements.load(prefs, true).get("adr").phrase);
    assertTrue(TextReplacements.load(prefs, false).isEmpty());

    TextReplacements.save(prefs, "adr", "adr", "123 Main Street", true, SpaceMode.DEFAULT);
    assertTrue(TextReplacements.isEnabled(prefs, "adr"));
    assertEquals("123 Main Street", TextReplacements.load(prefs, false).get("adr").phrase);
  }

  @Test
  public void renameAndDeleteRemoveOldDisabledAndSpacingFlags()
  {
    SharedPreferences prefs = preferences(Collections.emptyMap());
    TextReplacements.save(prefs, null, "home", "My address", false, SpaceMode.OMIT);
    TextReplacements.save(prefs, "home", "adr", "My address", false, SpaceMode.OMIT);
    assertFalse(TextReplacements.load(prefs, true).containsKey("home"));
    assertTrue(TextReplacements.isEnabled(prefs, "home"));
    assertEquals(SpaceMode.DEFAULT, TextReplacements.spaceMode(prefs, "home"));
    assertFalse(TextReplacements.isEnabled(prefs, "adr"));
    assertEquals(SpaceMode.OMIT, TextReplacements.spaceMode(prefs, "adr"));

    TextReplacements.delete(prefs, "adr");
    assertTrue(prefs.getAll().isEmpty());
  }

  @Test
  public void spacingOverridesWinInBothDirectionsAndCanInheritAgain()
  {
    SharedPreferences prefs = preferences(Collections.singletonMap("omw", "On my way!"));
    TextReplacements.save(prefs, null, "mail", "me@example.net", true, SpaceMode.OMIT);
    TextReplacements.save(prefs, null, "thanks", "Thank you!", true, SpaceMode.ADD);

    assertTrue(TextReplacements.defaultAppendSpace(prefs));
    assertTrue(TextReplacements.load(prefs, false).get("omw").appendSpace);
    assertFalse(TextReplacements.load(prefs, false).get("mail").appendSpace);

    TextReplacements.setDefaultAppendSpace(prefs, false);
    assertFalse(TextReplacements.defaultAppendSpace(prefs));
    assertFalse(TextReplacements.load(prefs, false).get("omw").appendSpace);
    assertFalse(TextReplacements.load(prefs, false).get("mail").appendSpace);
    assertTrue(TextReplacements.load(prefs, false).get("thanks").appendSpace);

    TextReplacements.save(prefs, "thanks", "thanks", "Thank you!", true, SpaceMode.DEFAULT);
    assertFalse(TextReplacements.load(prefs, false).get("thanks").appendSpace);
    assertEquals(SpaceMode.DEFAULT, TextReplacements.spaceMode(prefs, "thanks"));
  }

  private static SharedPreferences preferences(Map<String, ?> initial)
  {
    Map<String, Object> values = new HashMap<>(initial);
    SharedPreferences.Editor editor = (SharedPreferences.Editor)Proxy.newProxyInstance(
        SharedPreferences.Editor.class.getClassLoader(), new Class<?>[]{SharedPreferences.Editor.class},
        (proxy, method, args) -> {
          switch (method.getName())
          {
            case "putString":
            case "putBoolean": values.put((String)args[0], args[1]); return proxy;
            case "remove": values.remove(args[0]); return proxy;
            case "apply": return null;
            default: throw new AssertionError(method.getName());
          }
        });
    return (SharedPreferences)Proxy.newProxyInstance(SharedPreferences.class.getClassLoader(),
        new Class<?>[]{SharedPreferences.class}, (proxy, method, args) -> {
          switch (method.getName())
          {
            case "getAll": return new HashMap<>(values);
            case "getBoolean": return values.getOrDefault(args[0], args[1]);
            case "edit": return editor;
            default: throw new AssertionError(method.getName());
          }
        });
  }
}
