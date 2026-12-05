package juloo.keyboard2;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.NavigableMap;
import org.junit.Test;
import static org.junit.Assert.*;

public class SuggestionLanguageCycleTest
{
  @Test
  public void eitherDirectionTogglesBetweenCzechAndEnglishPacks()
  {
    NavigableMap<String, String> choices = SuggestionLanguageCycle.choices(
        Collections.emptySet(), Arrays.asList("en", "cs"), null);
    for (boolean forward : new boolean[] {true, false})
    {
      assertEquals("en", SuggestionLanguageCycle.next(choices, "cs", forward));
      assertEquals("cs", SuggestionLanguageCycle.next(choices, "en", forward));
    }
  }

  @Test
  public void usesThePreferredInstalledDictionaryForEachLanguage()
  {
    NavigableMap<String, String> choices = SuggestionLanguageCycle.choices(
        new HashSet<>(Arrays.asList("en_AU", "cs", "en_US")),
        Arrays.asList("fr-FR", "en-GB", "cs-CZ"), "en_US");
    assertEquals(3, choices.size());
    assertEquals("en_US", SuggestionLanguageCycle.next(choices, "cs", true));
    assertEquals("fr", SuggestionLanguageCycle.next(choices, "cs", false));
    assertEquals("cs", SuggestionLanguageCycle.next(choices, "fr", true));
  }

  @Test
  public void regionalVariantsAloneDoNotEnableSwitching()
  {
    NavigableMap<String, String> choices = SuggestionLanguageCycle.choices(
        Collections.singleton("en_GB"), Arrays.asList("en", "en-US", "unknown"), null);
    assertEquals("en_GB", choices.get("en"));
    assertNull(SuggestionLanguageCycle.next(choices, "en", true));
  }
}
