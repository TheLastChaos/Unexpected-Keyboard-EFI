package juloo.keyboard2.suggestions;

import java.util.concurrent.Executor;

/** Only work for the current editor request can publish. Queued work for
    earlier words is skipped and a result already in flight is discarded. */
final class SuggestionRequests
{
  private final Executor _worker;
  private final Executor _ui;
  private volatile int _generation;

  SuggestionRequests(Executor worker, Executor ui)
  {
    _worker = worker;
    _ui = ui;
  }

  void cancel()
  {
    _generation++;
  }

  void submit(Request request)
  {
    int generation = ++_generation;
    _worker.execute(() -> {
      if (_generation != generation)
        return;
      SuggestionRanker.Result result = request.compute();
      _ui.execute(() -> {
        if (_generation == generation)
          request.publish(result);
      });
    });
  }

  interface Request
  {
    SuggestionRanker.Result compute();
    void publish(SuggestionRanker.Result result);
  }
}
