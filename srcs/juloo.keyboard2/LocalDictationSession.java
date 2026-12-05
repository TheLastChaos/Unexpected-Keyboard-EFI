package juloo.keyboard2;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A single IME dictation session. Audio stays in RAM. Call its controls on the main thread. */
final class LocalDictationSession
{
  interface Listener
  {
    void onReady();
    void onSpeechStart(boolean editedSinceSpeechStarted);
    void onTranscript(String text, boolean isFinal);
    void onError(String message);
    void onStopped();
  }

  // Serial ownership prevents a quick restart from loading two copies of the large encoder.
  private static final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final Handler main = new Handler(Looper.getMainLooper());
  private final File modelDirectory;
  private final Listener listener;
  private final SpeechJobs jobs = new SpeechJobs();
  private volatile boolean stopping, cancelled;
  private boolean started;
  private volatile String captureError;

  LocalDictationSession(File modelDirectory, Listener listener)
  {
    this.modelDirectory = modelDirectory; // The keyboard acquired this generation for the session.
    this.listener = listener;
  }

  void start()
  {
    if (started) throw new IllegalStateException("Dictation session already started.");
    started = true;
    worker.execute(this::run);
  }

  /** Stop listening and flush what was already heard. */
  void stop() { stopping = true; }

  /** Keep recording and deliver any words the user has not yet seen. */
  void manualEdit() { jobs.manualEdit(); }

  /** The underlying editor connection changed. Drop audio belonging to that connection. */
  void boundary() { jobs.boundary(); }

  /** Field loss, keyboard dismissal or destruction. Never send another editor callback. */
  void cancel()
  {
    cancelled = stopping = true;
    jobs.boundary();
    jobs.finish();
  }

  private void run()
  {
    Thread recording = null;
    try
    {
      if (stopping) return;
      try (ParakeetModel model = new ParakeetModel(modelDirectory))
      {
        if (stopping) return;
        recording = new Thread(this::capture, "Keyboard microphone");
        recording.start();
        SpeechJobs.Job job;
        while ((job = jobs.take()) != null)
        {
          final int epoch = job.epoch;
          if (epoch != jobs.epoch()) continue;
          if (job.samples == null)
          {
            int editsAtCapture = job.editsAtCapture;
            post(epoch, () -> listener.onSpeechStart(jobs.editedSince(editsAtCapture)));
          }
          else
          {
            String text = job.samples.length < ParakeetFeatures.HOP * 2 ? "" : model.transcribe(job.samples);
            final boolean isFinal = job.isFinal;
            post(epoch, () -> listener.onTranscript(text, isFinal));
          }
        }
        if (captureError != null) throw new IOException(captureError);
      }
    }
    catch (Exception | LinkageError | OutOfMemoryError e)
    {
      String message = e instanceof OutOfMemoryError ? "Insufficient memory for the speech model." :
          e.getMessage() != null ? e.getMessage() : "Built-in dictation could not start.";
      main.post(() -> { if (!cancelled) listener.onError(message); });
    }
    finally
    {
      stopping = true;
      if (recording != null)
      {
        try { recording.join(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
      }
      SpeechModelPack.release(modelDirectory);
      main.post(() -> { if (!cancelled) listener.onStopped(); });
    }
  }

  private void post(int epoch, Runnable event)
  {
    main.post(() -> { if (!cancelled) jobs.deliver(epoch, event); });
  }

  private void offer(int epoch, short[] samples, boolean isFinal)
  {
    if (!jobs.offer(epoch, samples, isFinal))
    {
      captureError = "Speech recognition fell behind. Please start dictation again.";
      stopping = true;
    }
  }

  @SuppressLint("MissingPermission") // The IME checks RECORD_AUDIO before starting the session.
  private void capture()
  {
    AudioRecord mic = null;
    try
    {
      int minimum = AudioRecord.getMinBufferSize(SpeechChunker.RATE, AudioFormat.CHANNEL_IN_MONO,
          AudioFormat.ENCODING_PCM_16BIT);
      if (minimum <= 0) throw new IOException("16 kHz microphone capture is unavailable.");
      mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SpeechChunker.RATE,
          AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minimum, 8192));
      if (mic.getState() != AudioRecord.STATE_INITIALIZED)
        throw new IOException("The microphone could not be opened.");
      if (stopping) return;
      mic.startRecording();
      if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
        throw new IOException("The microphone did not start recording.");
      main.post(() -> { if (!stopping) listener.onReady(); });
      short[] block = new short[SpeechChunker.BLOCK];
      class Capture implements SpeechChunker.Sink
      {
        int epoch = jobs.epoch();
        public void started() { offer(epoch, null, false); }
        public void samples(short[] pcm, boolean isFinal) { offer(epoch, pcm, isFinal); }
      }
      Capture capture = new Capture();
      SpeechChunker chunker = new SpeechChunker(capture);
      while (!stopping)
      {
        int n = mic.read(block, 0, block.length);
        if (n <= 0) throw new IOException("The microphone stopped delivering audio.");
        if (capture.epoch != jobs.epoch())
        {
          capture.epoch = jobs.epoch();
          chunker.reset();
          continue;
        }
        chunker.accept(block, n);
      }
      if (!cancelled) chunker.finish();
    }
    catch (Exception | OutOfMemoryError e)
    {
      captureError = e.getMessage() == null ? "Microphone capture failed." : e.getMessage();
    }
    finally
    {
      try { if (mic != null) mic.release(); }
      finally { jobs.finish(); }
    }
  }
}
