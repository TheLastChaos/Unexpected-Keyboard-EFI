package juloo.keyboard2.sentence;

import android.os.Handler;
import android.os.SystemClock;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import juloo.keyboard2.Logs;
import juloo.keyboard2.SentenceTarget;

/** Debounce editor snapshots and publish only results for the current editor state. */
public final class SentenceCorrectionController
{
  private static final long PAUSE_MS = 350;
  private static final int MAX_SENTENCE_CHARS = 1024;

  public interface Host
  {
    SentenceTarget sentenceTarget();
    void showSentences(SentenceTarget source, List<String> replacements);
    void sentencePackUnavailable();
  }

  private final Handler _main;
  private final Host _host;
  private final ExecutorService _worker = Executors.newSingleThreadExecutor();
  private final Runnable _request = this::request;
  // Written on the main thread, read by the model worker.
  private volatile int _generation;
  private long _lastActivity;
  private Future<?> _inference;
  private File _pack;
  private boolean _active;
  private boolean _unavailable;
  private boolean _closed;
  private SentenceTarget _cachedSource;
  private int _maxProposals = 1;
  private List<String> _cachedCorrections = Collections.emptyList();
  // Access native sessions on the worker only.
  private CzechSentenceModel _model;
  private CzechTokenizer _tokenizer;

  public SentenceCorrectionController(Handler main, Host host)
  {
    _main = main;
    _host = host;
  }

  public void setPack(File pack)
  {
    if (Objects.equals(pack, _pack) || _closed)
      return;
    if (_pack != null)
      _worker.execute(this::closeSessions);
    _pack = pack;
    _unavailable = false;
    invalidate();
  }

  public boolean isAvailable()
  {
    return !_closed && _pack != null && !_unavailable;
  }

  public void setActive(boolean active)
  {
    if (active == _active)
      return;
    _active = active;
    invalidate();
  }

  public void setMaxProposals(int maxProposals)
  {
    if (_maxProposals != maxProposals)
    {
      _maxProposals = maxProposals;
      invalidate();
    }
  }

  /** Viewport and field changes invalidate even a result for the same text. */
  public void invalidate()
  {
    _cachedSource = null;
    _cachedCorrections = Collections.emptyList();
    _host.showSentences(null, _cachedCorrections);
    editorChanged();
  }

  public void editorChanged()
  {
    _generation++;
    _lastActivity = SystemClock.elapsedRealtime();
    _main.removeCallbacks(_request);
    if (_inference != null)
    {
      _inference.cancel(true);
      _inference = null;
    }
    if (!_active || !isAvailable())
      return;

    // Leave an already completed suggestion visible through trailing spaces,
    // where the target range and sentence are unchanged.
    if (_cachedSource != null)
    {
      SentenceTarget target = _host.sentenceTarget();
      if (sameSentence(_cachedSource, target))
      {
        if (!_cachedSource.samePositionAndContext(target))
        {
          _cachedSource = target;
          _host.showSentences(target, _cachedCorrections);
        }
        return;
      }
      _cachedSource = null;
      _cachedCorrections = Collections.emptyList();
      _host.showSentences(null, _cachedCorrections);
    }
    _main.postDelayed(_request, PAUSE_MS);
  }

  private void request()
  {
    if (!_active || !isAvailable())
      return;
    SentenceTarget target = _host.sentenceTarget();
    if (target == null || target.text.length() > MAX_SENTENCE_CHARS)
      return;
    int generation = _generation;
    long lastActivity = _lastActivity;
    File pack = _pack;
    int maxProposals = _maxProposals;
    _inference = _worker.submit(() -> runCorrection(pack, target, generation, lastActivity, maxProposals));
  }

  private void runCorrection(File pack, SentenceTarget target, int generation, long lastActivity,
      int maxProposals)
  {
    if (_generation != generation)
      return;
    boolean cold = _model == null;
    if (cold)
    {
      try
      {
        _model = CzechSentenceModel.open(pack);
        if (_model.usesUdpipe())
          _tokenizer = CzechTokenizer.open(pack);
      }
      catch (Exception | LinkageError | OutOfMemoryError error)
      {
        reportUnavailable(pack, generation, "loading", error);
        return;
      }
    }
    if (_generation != generation)
      return;
    List<String> corrections = Collections.emptyList();
    try
    {
      if (_tokenizer == null)
        corrections = SentenceWhitespace.prepareRawProposals(target,
            _model.correct(target.text, maxProposals), maxProposals);
      else
        corrections = correctUdpipe(target, maxProposals, generation);
    }
    catch (LinkageError | OutOfMemoryError error)
    {
      reportUnavailable(pack, generation, "inference", error);
      return;
    }
    catch (Exception error)
    {
      // An unsupported sentence should leave the model available for the next one.
      if (_generation == generation && !Thread.currentThread().isInterrupted())
        Logs.debug("Sentence inference skipped: " + error.getClass().getSimpleName());
    }
    List<String> result = corrections;
    _main.post(() -> publish(target, result, generation, cold, lastActivity));
  }

  private List<String> correctUdpipe(SentenceTarget target, int maxProposals, int generation)
      throws java.io.IOException, ai.onnxruntime.OrtException
  {
    List<CzechTokenizer.Token> tokens = _tokenizer.tokenize(target.text);
    if (tokens.isEmpty() || _generation != generation)
      return Collections.emptyList();

    String[] words = new String[tokens.size()];
    int[] starts = new int[tokens.size()];
    int[] ends = new int[tokens.size()];
    StringBuilder input = new StringBuilder(target.text.length());
    for (int i = 0; i < tokens.size(); i++)
    {
      CzechTokenizer.Token token = tokens.get(i);
      words[i] = token.text;
      starts[i] = token.start;
      ends[i] = token.end;
      if (i > 0)
        input.append(' ');
      input.append(token.text);
    }
    List<String> outputs = _model.correct(input.toString(), maxProposals);
    return SentenceWhitespace.prepareProposals(target, words, starts, ends, outputs, maxProposals);
  }

  private void reportUnavailable(File pack, int generation, String stage, Throwable error)
  {
    closeSessions();
    if (_generation != generation || Thread.currentThread().isInterrupted())
      return;
    Logs.debug("Sentence model failed during " + stage + ": " + error.getClass().getSimpleName());
    _main.post(() -> {
      if (!_closed && _generation == generation && Objects.equals(_pack, pack))
      {
        _unavailable = true;
        invalidate();
        _host.sentencePackUnavailable();
      }
    });
  }

  private void publish(SentenceTarget target, List<String> result, int generation, boolean cold,
      long lastActivity)
  {
    if (_generation != generation || !_active || !isAvailable()
        || !target.samePositionAndContext(_host.sentenceTarget()))
      return;
    _cachedSource = target;
    _cachedCorrections = result;
    _host.showSentences(target, result);
    if (!result.isEmpty())
      Logs.debug("Sentence suggestion " + (cold ? "cold" : "warm") + " in "
          + (SystemClock.elapsedRealtime() - lastActivity) + " ms");
  }

  public boolean canApply(SentenceTarget target, String correction)
  {
    return _active && isAvailable() && target != null && correction != null
      && _cachedSource != null && _cachedSource.samePositionAndContext(target)
      && _cachedCorrections.contains(correction);
  }

  private static boolean sameSentence(SentenceTarget a, SentenceTarget b)
  {
    return a != null && b != null && a.start == b.start && a.end == b.end
      && a.unfinished == b.unfinished && a.text.equals(b.text);
  }

  public void close()
  {
    _closed = true;
    setActive(false);
    _worker.execute(this::closeSessions);
    _worker.shutdown();
  }

  private void closeSessions()
  {
    try
    {
      if (_model != null)
        _model.close();
    }
    catch (Exception error)
    {
      Logs.debug("Could not close the sentence model session");
    }
    finally
    {
      _model = null;
      if (_tokenizer != null)
        _tokenizer.close();
      _tokenizer = null;
    }
  }
}
