package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class WordTouchEvidenceTest
{
  @Test
  public void higherSpellingScoreForAHitNearTheNeighboringKey()
  {
    WordTouchEvidence center = touchOnG(47f, 50f, 80f);
    WordTouchEvidence nearH = touchOnG(91f, 50f, 80f);
    assertTrue(nearH.score("agoj", "ahoj") > center.score("agoj", "ahoj"));
    assertTrue(nearH.score("agoj", "ahoj") > nearH.score("agoj", "afoj"));
    assertEquals(0f, nearH.score("agoj", "agoj"), 0f);
    assertEquals(0f, nearH.score("agoj", "ahojte"), 0f);
  }

  @Test
  public void distanceUsesTheCurrentKeyScaleAndGeometry()
  {
    WordTouchEvidence cover = touchOnG(45.5f, 25f, 40f);
    WordTouchEvidence inner = touchOnG(91f, 50f, 80f);
    assertEquals(cover.score("agoj", "ahoj"), inner.score("agoj", "ahoj"), 0.0001f);

    WordTouchEvidence.Capture remapped = new WordTouchEvidence.Capture('g', 91f, 40f, 100f, 80f);
    remapped.consider('j', 100f, 0f, 94f, 80f);
    WordTouchEvidence evidence = atSecondLetter(remapped.finish());
    assertEquals(0f, evidence.score("agoj", "ahoj"), 0f);
    assertEquals(inner.score("agoj", "ahoj"), evidence.score("agoj", "ajoj"), 0.0001f);
  }

  @Test
  public void samplesAreImmutableAndUsedOnlyForTheActualTypedLetter()
  {
    WordTouchEvidence.Capture capture = new WordTouchEvidence.Capture('G', 91f, 40f, 100f, 80f);
    capture.consider('H', 100f, 0f, 94f, 80f);
    WordTouchEvidence.LetterTap[] samples = {null, capture.finish()};
    WordTouchEvidence evidence = new WordTouchEvidence(samples);
    samples[1] = null;
    capture.consider('J', 90f, 0f, 94f, 80f);

    assertTrue(evidence.score("aGoj", "ahoj") > 0f);
    assertEquals(0f, evidence.score("apoj", "ahoj"), 0f);
    assertEquals(0f, evidence.score("agoj", "ajoj"), 0f);
  }

  private static WordTouchEvidence touchOnG(float x, float keyWidth, float keyHeight)
  {
    float scale = keyWidth / 50f;
    WordTouchEvidence.Capture capture = new WordTouchEvidence.Capture(
        'g', x, keyHeight / 2f, 100f * scale, keyHeight);
    capture.consider('f', -100f * scale, 0f, 94f * scale, keyHeight);
    capture.consider('g', 0f, 0f, 94f * scale, keyHeight);
    capture.consider('h', 100f * scale, 0f, 94f * scale, keyHeight);
    return atSecondLetter(capture.finish());
  }

  private static WordTouchEvidence atSecondLetter(WordTouchEvidence.LetterTap tap)
  {
    return new WordTouchEvidence(new WordTouchEvidence.LetterTap[] {null, tap, null, null});
  }
}
