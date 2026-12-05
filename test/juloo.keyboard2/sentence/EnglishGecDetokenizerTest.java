package juloo.keyboard2.sentence;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class EnglishGecDetokenizerTest
{
  @Test public void restoresContractionsAndSentencePunctuation()
  {
    assertEquals("She doesn't like it.", EnglishGecDetokenizer.restore("She does n't like it ."));
    assertEquals("I have an apple.", EnglishGecDetokenizer.restore("I have an apple ."));
    assertEquals("They're here, aren't they?",
        EnglishGecDetokenizer.restore("They 're here , are n't they ?"));
    assertEquals("I won’t.", EnglishGecDetokenizer.restore("I wo n’t ."));
  }

  @Test public void leavesAnUnchangedSentenceUnchangedAfterDetokenizing()
  {
    String sentence = "This sentence is correct.";
    assertEquals(sentence, EnglishGecDetokenizer.restore("This sentence is correct ."));
    assertEquals(sentence, EnglishGecDetokenizer.restore(sentence));
  }

  @Test public void joinsQuotesBracketsAndDecimals()
  {
    assertEquals("He said, \"It costs $3.50 (really).\"",
        EnglishGecDetokenizer.restore("He said , `` It costs $ 3 . 50 -LRB- really -RRB- . ''"));
    assertEquals("He said \"yes.\"", EnglishGecDetokenizer.restore("He said \" yes . \""));
  }

  @Test public void refusesMultiParagraphOutput()
  {
    assertNull(EnglishGecDetokenizer.restore("First paragraph.\nMalformed output."));
  }
}
