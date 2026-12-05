package juloo.keyboard2;

import java.util.Arrays;

/** Segments 16 kHz microphone audio on pauses and keeps a short lead-in for soft consonants. */
final class SpeechChunker
{
  interface Sink
  {
    void started();
    void samples(short[] pcm, boolean isFinal);
  }

  static final int RATE = ParakeetFeatures.RATE, BLOCK = RATE / 50;
  private final Sink sink;
  private final short[] history = new short[RATE / 5];
  private final short[] phrase = new short[15 * RATE + BLOCK];
  private int historyEnd, historyCount, size, lastVoiced, nextPreview;
  private double noiseFloor;

  SpeechChunker(Sink sink)
  {
    this.sink = sink;
    reset();
  }

  void reset()
  {
    historyEnd = historyCount = size = lastVoiced = 0;
    noiseFloor = 36;
  }

  void accept(short[] block, int count)
  {
    double power = 0;
    for (int i = 0; i < count; i++) power += (double)block[i] * block[i];
    double rms = Math.sqrt(power / count);
    boolean voiced = rms > Math.max(75, noiseFloor * (size == 0 ? 2.8 : 1.8));

    if (size == 0 && !voiced)
    {
      noiseFloor = .96 * noiseFloor + .04 * Math.min(rms, 480);
      for (int i = 0; i < count; i++)
      {
        history[historyEnd] = block[i];
        historyEnd = (historyEnd + 1) % history.length;
      }
      historyCount = Math.min(history.length, historyCount + count);
      return;
    }
    if (size == 0)
    {
      int first = (historyEnd + history.length - historyCount) % history.length;
      for (int i = 0; i < historyCount; i++) phrase[i] = history[(first + i) % history.length];
      size = historyCount;
      historyEnd = historyCount = 0;
      nextPreview = size + RATE / 2;
      sink.started();
    }
    System.arraycopy(block, 0, phrase, size, count);
    size += count;
    if (voiced) lastVoiced = size;
    // At twelve seconds prefer an earlier natural pause before the hard fifteen-second cap.
    int pause = size < RATE * 12 ? RATE * 3 / 5 : RATE / 5;
    if (size - lastVoiced >= pause || size >= 15 * RATE)
      finish();
    else if (size >= nextPreview && voiced)
    {
      sink.samples(Arrays.copyOf(phrase, size), false);
      nextPreview = size + Math.max(RATE * 3 / 4, size / 5);
    }
  }

  void finish()
  {
    if (size > 0) sink.samples(Arrays.copyOf(phrase, Math.min(size, lastVoiced + RATE / 5)), true);
    size = lastVoiced = 0;
  }
}
