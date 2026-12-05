package juloo.keyboard2.sentence;

import java.util.Arrays;
import java.util.List;
import juloo.keyboard2.SentenceTarget;
import org.junit.Test;
import static org.junit.Assert.*;

public class SentenceWhitespaceTest
{
  @Test
  public void restoresOriginalGapsForAgreementAndPunctuation()
  {
    String sentence = "Děti už  přišli.";
    assertEquals("Děti už  přišly.", SentenceWhitespace.restore(sentence,
        new String[]{"Děti", "už", "přišli", "."},
        new int[]{0, 5, 9, 15}, new int[]{4, 7, 15, 16}, "Děti už přišly ."));
  }

  @Test
  public void insertsACommaAndDoesNotFinishAnUnfinishedSentence()
  {
    String sentence = "Ano děti přišli";
    SentenceTarget source = SentenceTarget.find(sentence, 0, sentence.length(), true);
    String output = SentenceWhitespace.restore(sentence,
        new String[]{"Ano", "děti", "přišli"}, new int[]{0, 4, 9}, new int[]{3, 8, 15},
        "Ano , děti přišly .");
    assertEquals("Ano, děti přišly.", output);
    assertEquals("Ano, děti přišly", source.prepareCorrection(output));
  }

  @Test
  public void preservesACompactDecimalWhenWordPieceSplitsItsPunctuation()
  {
    String sentence = "Mají 3.5 bodu.";
    assertEquals("Mají 3.5 bodů.", SentenceWhitespace.restore(sentence,
        new String[]{"Mají", "3.5", "bodu", "."}, new int[]{0, 5, 9, 13},
        new int[]{4, 8, 13, 14}, "Mají 3 . 5 bodů ."));
  }

  @Test
  public void keepsRankedAlternativesThatDifferAfterFormatting()
  {
    String sentence = "Děti už přišli";
    SentenceTarget source = SentenceTarget.find(sentence, 0, sentence.length(), true);
    String[] tokens = {"Děti", "už", "přišli"};
    int[] starts = {0, 5, 8};
    int[] ends = {4, 7, 14};
    List<String> outputs = Arrays.asList("Děti už přišli", "Děti už přišly .",
        "Děti už přišly", "Děti již přišly .", "Děti již dorazily");
    assertEquals(Arrays.asList("Děti už přišly", "Děti již přišly"),
        SentenceWhitespace.prepareProposals(source, tokens, starts, ends, outputs, 2));
  }

  @Test
  public void englishCandidatesAreDetokenizedBeforeChangeDetection()
  {
    String sentence = "She don't like it";
    SentenceTarget source = SentenceTarget.find(sentence, 0, sentence.length(), true, "en");
    assertEquals(java.util.Collections.singletonList("She doesn't like it"),
        SentenceWhitespace.prepareRawProposals(source, Arrays.asList(
            "She do n't like it .", "She does n't like it .", "She doesn't like it"), 3));
  }

  @Test
  public void unchangedTokensProduceTheExactSource()
  {
    String sentence = "Chci\u00A0byt  v Praze.";
    assertEquals(sentence, SentenceWhitespace.restore(sentence,
        new String[]{"Chci", "byt", "v", "Praze", "."},
        new int[]{0, 5, 10, 12, 17}, new int[]{4, 8, 11, 17, 18},
        "Chci byt v Praze ."));
    assertNull(SentenceWhitespace.restore(sentence, new String[]{"Chci"},
        new int[]{0}, new int[]{4}, "Chci\nbyt"));
  }
}
