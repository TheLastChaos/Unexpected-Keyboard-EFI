package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class SentenceLanguageTest
{
  @Test
  public void switchesWithTheKeyboardLanguageWithoutADictionary()
  {
    assertEquals("cs", SentenceLanguage.resolve(null, "cs-CZ", "en"));
    assertEquals("en", SentenceLanguage.resolve(null, "en-GB", "cs"));
    assertEquals("fr", SentenceLanguage.resolve(null, "fr-FR", "cs"));
  }

  @Test
  public void explicitDictionaryChoiceTakesPrecedenceForTheCurrentLayout()
  {
    assertEquals("en", SentenceLanguage.resolve("en_US", "cs-CZ", "cs"));
    assertEquals("cs", SentenceLanguage.resolve("cs", "en-US", "en"));
    assertEquals("cs", SentenceLanguage.resolve(null, "unknown", "cs"));
  }

  @Test
  public void englishAbbreviationsDoNotSplitTheSentence()
  {
    String source = "I saw Dr. Smith, e.g. at work. They is here.";
    SentenceTarget first = SentenceTarget.find(source, 0, source.indexOf("Smith"), true, "en");
    assertNotNull(first);
    assertEquals("I saw Dr. Smith, e.g. at work.", first.text);
    SentenceTarget last = SentenceTarget.find(source, 0, source.length(), true, "en");
    assertEquals("They is here.", last.text);
  }
}
