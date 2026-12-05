package juloo.keyboard2;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Immutable touch samples indexed by UTF-16 position in the target word. */
public final class WordTouchEvidence
{
  public static final WordTouchEvidence EMPTY = new WordTouchEvidence(new LetterTap[0]);
  private final LetterTap[] _taps;

  public WordTouchEvidence(LetterTap[] taps)
  {
    _taps = taps.clone();
  }

  public float proximityAt(int index, char typed, char alternative)
  {
    Float score = nearbyLettersAt(index, typed).get(Character.toLowerCase(alternative));
    return score == null ? 0f : score;
  }

  /** Nearby letters from the original tap, if it still matches this position. */
  public Map<Character, Float> nearbyLettersAt(int index, char typed)
  {
    if (index < 0 || index >= _taps.length)
      return Collections.emptyMap();
    LetterTap tap = _taps[index];
    return tap != null && Character.toLowerCase(typed) == tap._typed
      ? tap._proximity : Collections.emptyMap();
  }

  /** Average proximity of substitutions. Missing evidence contributes zero. */
  public float score(String typed, String candidate)
  {
    if (typed.length() != candidate.length())
      return 0f;
    float total = 0f;
    int changes = 0;
    for (int i = 0; i < typed.length(); i++)
    {
      char from = typed.charAt(i);
      char to = candidate.charAt(i);
      if (Character.toLowerCase(from) != Character.toLowerCase(to))
      {
        total += proximityAt(i, from, to);
        changes++;
      }
    }
    return changes == 0 ? 0f : total / changes;
  }

  /** Nearby letters for one ordinary key tap. */
  public static final class LetterTap
  {
    private final char _typed;
    private final Map<Character, Float> _proximity;

    private LetterTap(char typed, Map<Character, Float> proximity)
    {
      _typed = Character.toLowerCase(typed);
      _proximity = Collections.unmodifiableMap(new HashMap<>(proximity));
    }
  }

  /** Collect nearby key centers in units of the active view's key dimensions. */
  static final class Capture
  {
    private static final float MAX_DISTANCE_SQUARED = 1.5f;
    private final char _typed;
    private final float _x, _y, _keyWidth, _rowHeight;
    private final Map<Character, Float> _proximity = new HashMap<>();

    Capture(char typed, float x, float y, float keyWidth, float rowHeight)
    {
      _typed = typed;
      _x = x;
      _y = y;
      _keyWidth = Math.max(1f, keyWidth);
      _rowHeight = Math.max(1f, rowHeight);
    }

    void consider(char letter, float left, float top, float width, float height)
    {
      float dx = (left + width / 2f - _x) / _keyWidth;
      float dy = (top + height / 2f - _y) / _rowHeight;
      float proximity = 1f - (dx * dx + dy * dy) / MAX_DISTANCE_SQUARED;
      if (proximity <= 0f)
        return;
      char candidate = Character.toLowerCase(letter);
      Float previous = _proximity.get(candidate);
      if (previous == null || proximity > previous)
        _proximity.put(candidate, proximity);
    }

    LetterTap finish()
    {
      return new LetterTap(_typed, _proximity);
    }
  }
}
