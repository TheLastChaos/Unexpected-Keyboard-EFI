package juloo.keyboard2;

import java.util.ArrayDeque;

/** Ordered capture-to-decoder handoff. A null sample buffer marks the start of a phrase. */
final class SpeechJobs
{
  static final class Job
  {
    final int epoch, editsAtCapture;
    final short[] samples;
    final boolean isFinal;

    Job(int epoch, int editsAtCapture, short[] samples, boolean isFinal)
    {
      this.epoch = epoch;
      this.editsAtCapture = editsAtCapture;
      this.samples = samples;
      this.isFinal = isFinal;
    }
  }

  private final ArrayDeque<Job> pending = new ArrayDeque<>();
  private volatile int epoch, edits;
  private boolean finished;

  int epoch() { return epoch; }

  /** A main-thread edit preserves pending audio but changes who owns the insertion point. */
  void manualEdit() { edits++; }

  boolean editedSince(int editsAtCapture) { return edits != editsAtCapture; }

  synchronized void boundary()
  {
    epoch++;
    pending.clear();
    notifyAll();
  }

  synchronized void finish()
  {
    finished = true;
    notifyAll();
  }

  synchronized Job take() throws InterruptedException
  {
    while (pending.isEmpty() && !finished) wait();
    return pending.pollFirst();
  }

  synchronized boolean offer(int recordedEpoch, short[] samples, boolean isFinal)
  {
    if (finished || recordedEpoch != epoch) return true;
    Job last = pending.peekLast();
    // Supersede queued previews from the same phrase. Never supersede a final or a start marker.
    if (samples != null && last != null && last.samples != null && !last.isFinal)
      pending.removeLast();
    if (pending.size() >= 16) return false;
    pending.addLast(new Job(epoch, edits, samples, isFinal));
    notifyAll();
    return true;
  }

  // An old editor may have gone away after decoding but before this queued UI callback.
  void deliver(int decodedEpoch, Runnable callback)
  {
    if (decodedEpoch == epoch) callback.run();
  }
}
