package juloo.keyboard2;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParakeetAudioTest
{
  @Test public void frontendMatchesDirectDftReference()
  {
    short[] pcm = new short[3200];
    for (int i = 0; i < pcm.length; i++)
      pcm[i] = (short)((i < 1600 ? 1 : .35) * Math.sin(2 * Math.PI * 440 * i / 16000) * 8192);
    float[] mels = new ParakeetFeatures(128).extract(pcm);
    assertEquals(128 * 20, mels.length);
    // Independently calculated with a direct DFT, centered Hann window, Slaney filters and sample variance.
    assertEquals(2.65463, mels[5 * 20], .002);
    assertEquals(1.02846, mels[18 * 20 + 5], .002);
    assertEquals(2.37063, mels[24 * 20 + 10], .002);
    assertEquals(-.47980, mels[80 * 20 + 15], .002);
  }

  private static final class Audio implements SpeechChunker.Sink
  {
    final SpeechChunker chunker = new SpeechChunker(this);
    final ArrayList<String> events = new ArrayList<>();
    final ArrayList<short[]> finals = new ArrayList<>();
    public void started() { events.add("start"); }
    public void samples(short[] pcm, boolean isFinal)
    {
      events.add(isFinal ? "final" : "partial");
      if (isFinal) finals.add(pcm);
    }
    void feed(int blocks, int level)
    {
      short[] pcm = new short[SpeechChunker.BLOCK];
      Arrays.fill(pcm, (short)level);
      for (int i = 0; i < blocks; i++) chunker.accept(pcm, pcm.length);
    }
  }

  @Test public void pausesFinalizeEachUtteranceOnceAndKeepListening()
  {
    Audio a = new Audio();
    a.feed(60, 0);
    assertTrue(a.events.isEmpty());
    a.feed(35, 1000);
    a.feed(40, 0);
    a.feed(35, 1000);
    a.chunker.finish();
    a.chunker.finish();
    assertEquals(Arrays.asList("start","partial","final","start","partial","final"), a.events);
  }

  @Test public void editBoundaryDiscardsOldAudioAndPreroll()
  {
    Audio a = new Audio();
    a.feed(20, 2000);
    a.chunker.reset();
    a.feed(10, 800);
    a.chunker.finish();
    assertEquals(Arrays.asList("start","start","final"), a.events);
    for (short sample : a.finals.get(0)) assertEquals(800, sample);
  }

  @Test public void longDictationBoundsEveryDecodeWindow()
  {
    Audio a = new Audio();
    a.feed(1600, 1000);
    a.chunker.finish();
    assertEquals(3, a.finals.size());
    for (short[] audio : a.finals) assertTrue(audio.length <= 15 * SpeechChunker.RATE);
  }
}
