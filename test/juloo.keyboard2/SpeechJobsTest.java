package juloo.keyboard2;

import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpeechJobsTest
{
  @Test public void delayedDecodePreservesPhraseOrderAndCoalescesOnlyPartials() throws Exception
  {
    SpeechJobs jobs = new SpeechJobs();
    int epoch = jobs.epoch();
    jobs.offer(epoch, null, false);
    jobs.offer(epoch, new short[]{1}, false);
    jobs.offer(epoch, new short[]{2}, false);
    jobs.offer(epoch, new short[]{3}, true);
    // The second utterance begins while the first final is waiting on the decoder.
    jobs.offer(epoch, null, false);
    jobs.offer(epoch, new short[]{4}, false);
    jobs.offer(epoch, new short[]{5}, false);
    jobs.finish();
    assertNull(jobs.take().samples);
    SpeechJobs.Job firstFinal = jobs.take();
    assertTrue(firstFinal.isFinal);
    assertArrayEquals(new short[]{3}, firstFinal.samples);
    assertNull(jobs.take().samples);
    SpeechJobs.Job latest = jobs.take();
    assertFalse(latest.isFinal);
    assertArrayEquals(new short[]{5}, latest.samples);
    assertNull(jobs.take());
  }

  @Test public void manualEditKeepsAudioAndMarksOnlyAlreadyStartedPhrases() throws Exception
  {
    SpeechJobs jobs = new SpeechJobs();
    int epoch = jobs.epoch();
    jobs.offer(epoch, null, false);
    SpeechJobs.Job delayedStart = jobs.take(); // Its main-thread callback has not run yet.
    jobs.offer(epoch, new short[]{1}, false);
    jobs.offer(epoch, new short[]{2}, true);
    jobs.offer(epoch, null, false); // Another phrase is already queued.
    jobs.manualEdit();
    jobs.offer(epoch, new short[]{3}, true);
    jobs.offer(epoch, null, false); // Speech that actually begins after the edit.
    jobs.offer(epoch, new short[]{4}, true);
    jobs.finish();

    assertTrue(jobs.editedSince(delayedStart.editsAtCapture));
    assertArrayEquals(new short[]{2}, jobs.take().samples);
    assertTrue(jobs.editedSince(jobs.take().editsAtCapture));
    assertArrayEquals(new short[]{3}, jobs.take().samples);
    assertFalse(jobs.editedSince(jobs.take().editsAtCapture));
    assertArrayEquals(new short[]{4}, jobs.take().samples);
    assertNull(jobs.take());
  }

  @Test public void editorRebindInvalidatesCapturedInFlightAndAlreadyDecodedWork() throws Exception
  {
    SpeechJobs jobs = new SpeechJobs();
    int previous = jobs.epoch();
    jobs.offer(previous, null, false);
    jobs.offer(previous, new short[]{1}, false);
    jobs.take();
    SpeechJobs.Job decoding = jobs.take();
    jobs.offer(previous, new short[]{2}, true);
    jobs.boundary();
    int current = jobs.epoch();
    jobs.offer(previous, new short[]{3}, true); // The editor changed mid-read.
    jobs.offer(current, null, false);
    jobs.offer(current, new short[]{4}, true);
    jobs.finish();

    ArrayList<String> visible = new ArrayList<>();
    jobs.deliver(previous, () -> visible.add("old queued UI result"));
    jobs.deliver(decoding.epoch, () -> visible.add("old in-flight partial"));
    jobs.deliver(jobs.take().epoch, () -> visible.add("new start"));
    SpeechJobs.Job finalResult = jobs.take();
    assertArrayEquals(new short[]{4}, finalResult.samples);
    jobs.deliver(finalResult.epoch, () -> visible.add("new phrase"));
    assertEquals(Arrays.asList("new start", "new phrase"), visible);
    assertNull(jobs.take());
  }
}
