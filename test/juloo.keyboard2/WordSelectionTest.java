package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class WordSelectionTest
{
  @Test
  public void selectsWordAtInteriorAndTrailingCursor()
  {
    assertWord("an example.", 6, 3, 10);
    assertWord("an example.", 10, 3, 10);
    assertWord("an example", 10, 3, 10);
  }

  @Test
  public void selectsWordAtItsStart()
  {
    assertWord("example", 0, 0, 7);
    assertWord("an example", 3, 3, 10);
  }

  @Test
  public void includesAccentsAndContractions()
  {
    assertWord("má kůň.", 6, 3, 6);
    assertWord("ma\u0301 ku\u030an\u030c.", 8, 4, 9);
    assertWord("we don't.", 6, 3, 8);
    assertWord("🙂 Účet!", 7, 3, 7);
  }

  @Test
  public void leavesPunctuationAndWhitespaceAlone()
  {
    assertNull(WordSelection.atCursor("  ,!", 1, true, true));
    assertNull(WordSelection.atCursor("word   other", 5, true, true));
    assertNull(WordSelection.atCursor("", 0, true, true));
  }

  @Test
  public void doesNotSelectClippedWord()
  {
    assertNull(WordSelection.atCursor("ample.", 2, false, true));
    assertNull(WordSelection.atCursor("an exam", 5, true, false));
    WordSelection word = WordSelection.atCursor(" an example. ", 6, false, false);
    assertNotNull(word);
    assertEquals(4, word.start);
    assertEquals(11, word.end);
  }

  private static void assertWord(String text, int cursor, int start, int end)
  {
    WordSelection word = WordSelection.atCursor(text, cursor, true, true);
    assertNotNull(word);
    assertEquals(start, word.start);
    assertEquals(end, word.end);
  }
}
