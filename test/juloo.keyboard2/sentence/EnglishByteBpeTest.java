package juloo.keyboard2.sentence;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class EnglishByteBpeTest
{
  private static final String[] VOCABULARY = {
    "<s>", "<pad>", "</s>", "<unk>", "I", "h", "a", "s", "Ġ", "Ġh",
    "Ġha", "Ġhas", ".", "Ã", "©", "Ã©", "Ċ", "e", "'", "d", "'d", "<mask>"
  };

  private static EnglishByteBpe tokenizer() throws Exception
  {
    Map<String, Integer> vocabulary = new HashMap<>();
    for (int i = 0; i < VOCABULARY.length; i++)
      vocabulary.put(VOCABULARY[i], i);
    Map<String, Integer> merges = new HashMap<>();
    merges.put("Ġ h", 0);
    merges.put("Ġh a", 1);
    merges.put("Ġha s", 2);
    merges.put("Ã ©", 3);
    merges.put("' d", 4);
    return new EnglishByteBpe(vocabulary, merges);
  }

  @Test
  public void preservesWhitespaceAndMatchesContractionBoundaries() throws Exception
  {
    EnglishByteBpe tokenizer = tokenizer();
    assertArrayEquals(new long[] {0, 4, 8, 11, 12, 2}, tokenizer.encode("I  has."));
    assertArrayEquals(new long[] {0, 4, 20, 2}, tokenizer.encode("I'd"));
    assertArrayEquals(new long[] {0, 15, 16, 2}, tokenizer.encode("é\n"));
  }

  @Test
  public void decodesRawTextAndSkipsTheEnglishDecoderSeed() throws Exception
  {
    EnglishByteBpe tokenizer = tokenizer();
    assertEquals("I  has.", tokenizer.decode(new long[] {2, 0, 4, 8, 11, 12, 2, 17}));
    assertEquals("é\n", tokenizer.decode(new long[] {2, 13, 14, 16, 2}));
    assertNull(tokenizer.decode(new long[] {2, 13, 2})); // Incomplete UTF-8 byte sequence.
    assertNull(tokenizer.decode(new long[] {2, 3, 2})); // Unknown token.
  }

  @Test
  public void boundsTheContextWithoutTruncatingASentence() throws Exception
  {
    char[] text = new char[BartSentenceTokenizer.CONTEXT];
    java.util.Arrays.fill(text, 'e');
    assertNull(tokenizer().encode(new String(text)));
  }

  @Test
  public void onlyCompletedTrigramsAreRepeated()
  {
    long[] prefix = {0, 100, 34, 10, 100, 34};
    assertTrue(CzechSentenceModel.repeatsNgram(prefix, 10, 3));
    assertFalse(CzechSentenceModel.repeatsNgram(prefix, 25, 3));
    assertFalse(CzechSentenceModel.repeatsNgram(new long[] {0, 100}, 34, 3));
  }
}
