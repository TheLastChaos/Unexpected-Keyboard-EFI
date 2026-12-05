package juloo.keyboard2.suggestions;

import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import juloo.cdict.Cdict;
import juloo.keyboard2.Config;
import juloo.keyboard2.WordTarget;
import juloo.keyboard2.WordTouchEvidence;

/** Publish candidates for the current editor target and discard old results. */
public final class Suggestions
{
  public static final int MAX_COUNT = 3;
  private static final int DICTIONARY_RESULTS = 32;

  private final Callback _callback;
  private final Config _config;
  private final ExecutorService _worker = Executors.newSingleThreadExecutor();
  private final SuggestionRequests _requests;
  private boolean _started;
  private SuggestionRanker.Result _result;

  public final String[] suggestions = new String[MAX_COUNT];
  public int count;
  /** Retained for the optional emoji slot in the existing candidates view. */
  public String emoji_suggestion;
  /** Document target associated with the words currently on display. */
  public WordTarget target;

  public Suggestions(Callback callback, Config config)
  {
    _callback = callback;
    _config = config;
    Handler ui = new Handler(Looper.getMainLooper());
    _requests = new SuggestionRequests(_worker, command -> ui.post(command));
  }

  public void started()
  {
    _started = true;
    _requests.cancel();
    publish(null, null);
  }

  public void finished()
  {
    _started = false;
    _requests.cancel();
    publish(null, null);
  }

  public void close()
  {
    finished();
    _worker.shutdownNow();
  }

  public void currently_typed_word(WordTarget nextTarget, WordTouchEvidence touches, String undoWord)
  {
    _requests.cancel();
    if (!_started || !_config.suggestions_enabled || !_config.editor_config.should_show_candidates_view
        || nextTarget == null)
    {
      publish(null, null);
      return;
    }

    Cdict dictionary = _config.current_dictionary;
    // Remove earlier alternatives immediately. Grammar and undo do not need a
    // dictionary and can be shown without waiting for native dictionary work.
    publish(nextTarget, SuggestionRanker.rank(nextTarget.word, nextTarget.sentenceBefore,
        nextTarget.canComplete, null, touches, undoWord));
    if (dictionary == null || nextTarget.word.length() < 2)
      return;

    _requests.submit(new SuggestionRequests.Request()
    {
      @Override
      public SuggestionRanker.Result compute()
      {
        return SuggestionRanker.rank(nextTarget.word, nextTarget.sentenceBefore,
            nextTarget.canComplete, new NativeDictionary(dictionary), touches, undoWord);
      }

      @Override
      public void publish(SuggestionRanker.Result result)
      {
        Suggestions.this.publish(nextTarget, result);
      }
    });
  }

  /** Space may only apply a correction for the target still in the editor. */
  public String autocorrection(WordTarget current)
  {
    if (!_started || !_config.suggestions_enabled || !_config.editor_config.should_show_candidates_view
        || target == null || current == null || !target.samePositionAndContext(current))
      return null;
    return SpaceAutocorrect.choose(_config.space_bar_auto_complete, current.canComplete,
        current.word, _result);
  }

  private void publish(WordTarget nextTarget, SuggestionRanker.Result result)
  {
    target = nextTarget;
    _result = result;
    Arrays.fill(suggestions, null);
    count = result == null ? 0 : result.choices.length;
    if (count != 0)
      System.arraycopy(result.choices, 0, suggestions, 0, count);
    emoji_suggestion = null;
    _callback.set_suggestions(this);
  }

  /** Keep native dictionary details out of ranking and unit tests. */
  private static final class NativeDictionary implements SuggestionRanker.Dictionary
  {
    private final Cdict _dictionary;

    NativeDictionary(Cdict dictionary)
    {
      _dictionary = dictionary;
    }

    @Override
    public SuggestionRanker.Entry find(String query)
    {
      Cdict.Result result = _dictionary.find(query);
      return result.found ? entry(result.index) : null;
    }

    @Override
    public List<SuggestionRanker.Entry> nearby(String query)
    {
      return entries(_dictionary.distance(query, 1, DICTIONARY_RESULTS));
    }

    @Override
    public List<SuggestionRanker.Entry> completions(String query)
    {
      return entries(_dictionary.suffixes(_dictionary.find(query), DICTIONARY_RESULTS));
    }

    private List<SuggestionRanker.Entry> entries(int[] indices)
    {
      List<SuggestionRanker.Entry> entries = new ArrayList<>(indices.length);
      for (int index : indices)
        entries.add(entry(index));
      return entries;
    }

    private SuggestionRanker.Entry entry(int index)
    {
      return new SuggestionRanker.Entry(_dictionary.word(index), _dictionary.freq(index));
    }
  }

  public interface Callback
  {
    void set_suggestions(Suggestions suggestions);
  }
}
