package juloo.keyboard2;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import juloo.keyboard2.TextReplacements.Replacement;
import org.junit.Test;
import static org.junit.Assert.*;

public class TextReplacementEditTest
{
  private static final Map<String, Replacement> REPLACEMENTS =
      Collections.singletonMap("omw", new Replacement("On my way!", true));

  @Test
  public void matchesTheWholeShortcutAtTheActualCaret()
  {
    TextReplacementEdit edit = TextReplacementEdit.find(REPLACEMENTS, " ", "omw", 0, 3, true);
    assertNotNull(edit);
    assertEquals("On my way! ", edit.inserted);
    assertEquals("omw ", edit.restored);

    assertNull(TextReplacementEdit.find(REPLACEMENTS, " ", "tomw", 0, 4, true));
    assertNull(TextReplacementEdit.find(REPLACEMENTS, " ", "omward", 0, 3, true));
    assertNull(TextReplacementEdit.find(REPLACEMENTS, " ", "omw ", 0, 4, true));
    assertNull(TextReplacementEdit.find(REPLACEMENTS, " ", "omw", 7, 3, true));
  }

  @Test
  public void supportsAutoCapitalizationWithoutOverridingAnExactShortcut()
  {
    TextReplacementEdit capitalized =
        TextReplacementEdit.find(REPLACEMENTS, " ", "Omw", 0, 3, true);
    assertNotNull(capitalized);
    assertEquals("On my way! ", capitalized.inserted);
    assertEquals("Omw ", capitalized.restored);

    Map<String, Replacement> both = new HashMap<>(REPLACEMENTS);
    both.put("Omw", new Replacement("See you soon", true));
    assertEquals("See you soon ", TextReplacementEdit.find(both, " ", "Omw", 0, 3, true).inserted);
    assertNull(TextReplacementEdit.find(both, " ", "OMW", 0, 3, true));
  }

  @Test
  public void checksBothTheCurrentCaretAndTheInsertedTextBeforeUndo()
  {
    TextReplacementEdit edit =
        TextReplacementEdit.find(REPLACEMENTS, " ", "Next omw.", 40, 8, true);
    assertNotNull(edit);
    assertTrue(edit.matches("On my way! ", 45, 11));
    assertFalse(edit.matches("On my way! ", 46, 11));
    assertFalse(edit.matches("In my way! ", 45, 11));
    assertFalse(edit.matches("my way! ", 48, 8));
  }

  @Test
  public void spaceCanTriggerAnExactFormValueWithoutASeparator()
  {
    Map<String, Replacement> forms =
        Collections.singletonMap("mail", new Replacement("me@example.net", false));
    TextReplacementEdit edit = TextReplacementEdit.find(forms, " ", "Mail", 0, 4, true);
    assertNotNull(edit);
    assertEquals("me@example.net", edit.inserted);
    assertEquals("Mail ", edit.restored);
    assertEquals("", edit.separator);
    assertTrue(edit.matches("me@example.net", 0, "me@example.net".length()));
  }

  @Test
  public void preservesPunctuationAndWhitespaceExplicitlySavedInAPhrase()
  {
    Map<String, Replacement> forms =
        Collections.singletonMap("mail", new Replacement("me@example.net", false));
    TextReplacementEdit punctuation = TextReplacementEdit.find(forms, ",", "mail", 0, 4, true);
    assertEquals("me@example.net,", punctuation.inserted);
    assertEquals("mail,", punctuation.restored);

    Map<String, Replacement> spaced =
        Collections.singletonMap("mail", new Replacement("  example  ", false));
    TextReplacementEdit whitespace = TextReplacementEdit.find(spaced, " ", "mail", 0, 4, true);
    assertEquals("  example  ", whitespace.inserted);
  }

  @Test
  public void triggersOnSpaceAndPunctuationWithoutSplittingAContraction()
  {
    assertTrue(TextReplacementEdit.isSeparator(" "));
    assertTrue(TextReplacementEdit.isSeparator("."));
    assertTrue(TextReplacementEdit.isSeparator(","));
    assertFalse(TextReplacementEdit.isSeparator("'"));
    assertFalse(TextReplacementEdit.isSeparator("’"));
    assertFalse(TextReplacementEdit.isSeparator("-"));
    assertFalse(TextReplacementEdit.isSeparator("more "));
  }
}
