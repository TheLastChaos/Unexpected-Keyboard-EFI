package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class WordTargetTest
{
  @Test
  public void keepsTheFinishedWordThroughSpacesAndPunctuation()
  {
    WordTarget typing = target("Děti přišli|", true);
    assertTrue(typing.canComplete);
    assertEquals("Děti ", typing.sentenceBefore);
    for (String text : new String[] {"Děti přišli |", "Děti přišli.  |", "Děti přišli?! |"})
    {
      WordTarget finished = target(text, false);
      assertEquals("přišli", finished.word);
      assertEquals(typing.start, finished.start);
      assertEquals(typing.end, finished.end);
      assertFalse(finished.canComplete);
    }
  }

  @Test
  public void aNewLetterTakesFocusImmediatelyAndDeletionReturnsIt()
  {
    WordTarget old = target("Děti přišli |", false);
    WordTarget next = target("Děti přišli d|", true);
    assertEquals("d", next.word);
    assertFalse(old.samePositionAndContext(next));
    assertTrue(old.samePositionAndContext(target("Děti přišli |", false)));
  }

  @Test
  public void choosesTheWholeWordInsideAndTheLeftWordBetween()
  {
    WordTarget inside = target("Děti při|šli domů", false);
    assertEquals("přišli", inside.word);
    assertEquals(8, inside.cursor);
    assertEquals(5, inside.start);
    assertEquals(11, inside.end);
    assertFalse(inside.canComplete);
    assertEquals("přišli", target("Děti přišli |domů", false).word);
    assertEquals("přišli", target("Děti přišli |  domů", false).word);
    assertEquals("don't", target("They don|'t go", false).word);
    assertEquals("ku\u030an\u030c", target("má ku\u030a|n\u030c", false).word);
  }

  @Test
  public void neverCrossesAParagraphOrAnUnavailableWordBoundary()
  {
    assertNull(target("|This is the first paragraph", false));
    assertNull(target("They are.\n  |Here", false));
    assertNull(target("! |", false));
    assertNull(WordTarget.find("orrection", 2, 4, true, false));
    assertNull(WordTarget.find("They corr", 0, 9, false, false));
    assertNotNull(WordTarget.find(" They corr!", 20, 10, true, false));
  }

  @Test
  public void revalidationDetectsChangedWordContextAndPosition()
  {
    WordTarget expected = target("Děti přišli.  |", false);
    assertTrue(expected.samePositionAndContext(target("Děti přišli.  |", false)));
    assertFalse(expected.samePositionAndContext(target("Muži přišli.  |", false)));
    assertFalse(expected.samePositionAndContext(target("Děti přišly.  |", false)));
    assertFalse(expected.samePositionAndContext(target("Děti přišli?  |", false)));
    assertFalse(expected.samePositionAndContext(target("Děti přišli. | ", false)));
  }

  @Test
  public void replacementKeepsSeparatorsAndDocumentSuffix()
  {
    assertEquals("Děti přišly.  |", replace("Děti přišli.  |", "přišly"));
    assertEquals("They are.  |Ready", replace("They is.  |Ready", "are"));
    assertEquals("Děti při|šly domů", replace("Děti při|šli domů", "přišly"));
    assertFalse(target("They is|.  Ready", false).atDocumentEnd);
    assertTrue(target("They is|", false).atDocumentEnd);
  }

  @Test
  public void onlyTypingAtTheEndOfAWordAllowsACompletion()
  {
    assertTrue(target("pravděpo|", true).canComplete);
    assertFalse(target("pravděpo|", false).canComplete);
    assertFalse(target("pravděpo|dobně", true).canComplete);
    assertFalse(target("pravděpo |", true).canComplete);
  }

  private static WordTarget target(String marked, boolean typing)
  {
    return WordTarget.find(marked.replace("|", ""), 0, marked.indexOf('|'), true, typing);
  }

  private static String replace(String marked, String replacement)
  {
    WordTarget target = target(marked, false);
    String text = marked.replace("|", "");
    String changed = text.substring(0, target.start) + replacement + text.substring(target.end);
    int cursor = target.cursorAfterReplacement(replacement);
    return changed.substring(0, cursor) + "|" + changed.substring(cursor);
  }
}
