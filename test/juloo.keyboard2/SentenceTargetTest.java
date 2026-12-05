package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class SentenceTargetTest
{
  @Test
  public void finishedSentenceStaysSelectedThroughSpaces()
  {
    String typing = "Muži už přišli. Děti už přišli.";
    SentenceTarget recent = target(typing + "  |");
    assertEquals("Děti už přišli.", recent.text);
    assertFalse(recent.unfinished);
    assertEquals("Muži už přišli. Děti už přišly.  |",
        replace(typing + "  |", recent.prepareCorrection("Děti už přišly.")));

    assertEquals("Děti už přišli.", target(typing + "|").text);
    assertEquals("Děti už přišli.", target(typing + " |").text);
    assertEquals("A", target(typing + "  A|").text);
  }

  @Test
  public void anUnfinishedSentenceRemainsUnfinished()
  {
    SentenceTarget recent = target("Děti už přišli|");
    assertTrue(recent.unfinished);
    assertEquals("Děti už přišly", recent.prepareCorrection("Děti už přišly."));
    assertNull(recent.prepareCorrection("Děti už přišli."));
    assertEquals("Děti, už přišly", recent.prepareCorrection("Děti, už přišly."));
    assertEquals("„Děti už přišly“",
        target("„Děti už přišli“|").prepareCorrection("„Děti už přišly.“"));
    assertEquals("Pracuji, např.", target("Pracuji např.|").prepareCorrection("Pracuji, např."));
  }

  @Test
  public void ambiguousRewritesOnlyPrepareAReplacement()
  {
    SentenceTarget recent = target("Chci byt v Praze.|");
    String proposed = recent.prepareCorrection("Chci být v Praze.");
    assertEquals("Chci byt v Praze.", recent.text);
    assertEquals("Chci být v Praze.", proposed);
    assertNull(recent.prepareCorrection(recent.text));
  }

  @Test
  public void earlierSentenceIncludesTheTextRightOfTheCaret()
  {
    String input = "Děti už při|šli. Muži už přišli.";
    assertEquals("Děti už přišli.", target(input).text);
    assertEquals("Děti už při|šly. Muži už přišli.", replace(input, "Děti už přišly."));
    assertEquals("Děti už opravdu při|šly. Muži už přišli.",
        replace("Děti už při|šly. Muži už přišli.", "Děti už opravdu přišly."));
    assertEquals("Děti dorazily.|  Muži už přišli.",
        replace("Děti už přišli.|  Muži už přišli.", "Děti dorazily."));
  }

  @Test
  public void ignoresCommonCzechAbbreviationsAndDecimalPoints()
  {
    String input = "Potkal jsem např. Ing. Veselého v čase 3.5. Potom odešel.";
    assertEquals("Potkal jsem např. Ing. Veselého v čase 3.5.",
        target(input.replace("Veselého", "Vese|lého")).text);
    assertEquals("Potom odešel.", target(input + "|").text);
    assertEquals("Přišel Bc. J. Novák.", target("Přišel Bc. J. N|ovák. Čekám.").text);
    assertEquals("Jsem Ing. Novák", target("Jsem Ing.| Novák").text);
  }

  @Test
  public void avoidsCrossingParagraphsAndUnknownSnapshotEdges()
  {
    assertEquals("Děti už přišli", target("Muži už přišli.\nDěti už přišli|").text);
    assertNull(target("Muži už přišli.\n  |"));
    assertNull(SentenceTarget.find("i už přišli.", 3, 5, true));
    assertNull(SentenceTarget.find("Děti už přiš", 0, 5, false));
    assertEquals("Děti už přišli.",
        SentenceTarget.find("i už přišli. Děti už přišli. Dal", 3, 18, false).text);
  }

  @Test
  public void revalidationIncludesSeparatorsAndBoundaries()
  {
    SentenceTarget original = target("Muži šli.  Děti už přišli.  |");
    assertTrue(original.samePositionAndContext(target("Muži šli.  Děti už přišli.  |")));
    assertFalse(original.samePositionAndContext(target("Muži šli.  Děti už přišli. | ")));
    assertFalse(original.samePositionAndContext(target("Muži šli.  Děti už přišli. \u00a0|")));
    assertFalse(original.samePositionAndContext(target("Muži šli   Děti už přišli.  |")));
    assertFalse(original.samePositionAndContext(target("Muži šli.  Děti už přišly.  |")));
  }

  private static SentenceTarget target(String marked)
  {
    int cursor = marked.indexOf('|');
    return SentenceTarget.find(marked.substring(0, cursor) + marked.substring(cursor + 1),
        0, cursor, true);
  }

  private static String replace(String marked, String replacement)
  {
    SentenceTarget source = target(marked);
    String text = marked.replace("|", "");
    String changed = text.substring(0, source.start) + replacement + text.substring(source.end);
    int caret = source.cursorAfterReplacement(replacement);
    return changed.substring(0, caret) + "|" + changed.substring(caret);
  }
}
