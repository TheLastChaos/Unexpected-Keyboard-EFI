package juloo.keyboard2;

import juloo.keyboard2.KeyModifier;
import juloo.keyboard2.KeyValue;

/** Utils to make writing tests easier. */
public final class TestUtils
{
  /** Evaluate a macro and return the last key. Used to test KeyModifier.
      Similar to [KeyEventHandler.evaluate_macro]. */
  public static KeyValue eval(String... ks)
  {
    Pointers.Modifiers mods = Pointers.Modifiers.EMPTY;
    KeyValue kv = null;
    for (String next_k : ks)
    {
      kv = KeyModifier.modify(KeyValue.getKeyByName(next_k), mods);
      if (kv == null) break;
      if (!kv.hasFlagsAny(KeyValue.FLAG_SPECIAL))
        mods = Pointers.Modifiers.EMPTY;
      if (kv.hasFlagsAny(KeyValue.FLAG_LATCH))
        mods = mods.with_extra_mod(kv);
    }
    return kv;
  }

  /** A tap on a 100-pixel key centered at x=50, with one neighbor on each side. */
  public static WordTouchEvidence letterTap(String word, int index, float x, char left, char right)
  {
    char letter = word.charAt(index);
    WordTouchEvidence.Capture capture = new WordTouchEvidence.Capture(letter, x, 40f, 100f, 80f);
    capture.consider(left, -100f, 0f, 100f, 80f);
    capture.consider(letter, 0f, 0f, 100f, 80f);
    capture.consider(right, 100f, 0f, 100f, 80f);
    WordTouchEvidence.LetterTap[] taps = new WordTouchEvidence.LetterTap[word.length()];
    taps[index] = capture.finish();
    return new WordTouchEvidence(taps);
  }

  public static KeyValue key(String s)
  {
    return KeyValue.getKeyByName(s);
  }

  public static KeyValue str(String s)
  {
    return KeyValue.makeStringKey(s);
  }

  public static KeyValue str(String s, int flags)
  {
    return KeyValue.makeStringKey(s, flags);
  }
}
