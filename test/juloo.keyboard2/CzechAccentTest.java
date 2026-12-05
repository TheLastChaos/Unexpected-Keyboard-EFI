package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class CzechAccentTest
{
  @Test
  public void mapsEveryCzechPairInBothCases()
  {
    assertMapping("aeiouy", "áéíóúý", true);
    assertMapping("cdenrstuz", "čďěňřšťůž", false);
    assertMapping("cdfghjklmnpqrstvwxz", "cdfghjklmnpqrstvwxz", true);
    assertMapping("abfghijklmopqvwxy", "abfghijklmopqvwxy", false);
  }

  @Test
  public void replacesVariantsAndLeavesIdenticalAccentAlone()
  {
    assertEquals("éě", apply(apply("ee", 1, true), 2, false));
    assertEquals("úů", apply(apply("uu", 1, true), 2, false));
    assertEquals("ě", apply("é", 1, false));
    assertEquals("é", apply("ě", 1, true));
    assertEquals("ů", apply("ú", 1, false));
    assertEquals("ú", apply("ů", 1, true));
    assertEquals("Ů", apply("Ú", 1, false));
    assertEquals("Ú", apply("Ů", 1, true));
    assertNull(CzechAccent.precedingLetter("é", 1).replacement(true));
    assertNull(CzechAccent.precedingLetter("ů", 1).replacement(false));
  }

  @Test
  public void editsExactlyTheLetterBeforeTheCursor()
  {
    assertEquals("čaj", apply("caj", 1, false));
    assertEquals("kůň", apply(apply("kun", 2, false), 3, false));
    assertEquals("Účet", apply(apply("Ucet", 1, true), 2, false));
    assertEquals("sůd", apply("sud", 2, false));
    assertEquals("sud", apply("sud", 0, false));
    assertEquals("u🙂", apply("u🙂", 3, false));
    assertEquals("kůt", apply("ku\u0301t", 3, false));
    assertEquals("ku\u0301t", apply("ku\u0301t", 2, false));
    assertEquals("u\u0301", apply("u\u0301", 2, true));
  }

  @Test
  public void ringDependsOnCurrentCursorContext()
  {
    String text = "uÚůÜu\u0308c";
    for (int cursor : new int[] {1, 2, 3, 4, 6})
      assertTrue(CzechAccent.precedingLetter(text, cursor).usesRing());
    assertFalse(CzechAccent.precedingLetter(text, 7).usesRing());
    assertNull(CzechAccent.precedingLetter(text, 0));
  }

  private void assertMapping(String bases, String expected, boolean acute)
  {
    for (int i = 0; i < bases.length(); i++)
    {
      char base = bases.charAt(i);
      char accent = expected.charAt(i);
      assertEquals(String.valueOf(accent), apply(String.valueOf(base), 1, acute));
      assertEquals(String.valueOf(Character.toUpperCase(accent)),
          apply(String.valueOf(Character.toUpperCase(base)), 1, acute));
    }
  }

  private String apply(String text, int cursor, boolean acute)
  {
    CzechAccent letter = CzechAccent.precedingLetter(text, cursor);
    String replacement = letter == null ? null : letter.replacement(acute);
    if (replacement == null)
      return text;
    return text.substring(0, letter.start) + replacement + text.substring(letter.end);
  }
}
