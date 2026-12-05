package juloo.keyboard2.suggestions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import juloo.keyboard2.TestUtils;
import juloo.keyboard2.WordTouchEvidence;
import org.junit.Test;
import static org.junit.Assert.*;

public class SuggestionRankerTest
{
  @Test
  public void fixesOnlySupportedCzechAndEnglishAgreement()
  {
    SuggestionRanker.Result czech = rank("přišli", "Děti ", true, null);
    assertArrayEquals(new String[]{"přišly", "přišli"}, czech.choices);
    assertEquals("přišly", SpaceAutocorrect.choose(true, true, "přišli", czech));
    assertNull(SpaceAutocorrect.choose(false, true, "přišli", czech));
    assertNull(SpaceAutocorrect.choose(true, false, "přišli", czech));
    assertArrayEquals(new String[]{"přišli"}, rank("přišli", "Muži ", true, null).choices);
    assertArrayEquals(new String[]{"přišli"}, rank("přišli", "Muži a děti ", true, null).choices);

    assertEquals("odešly", rank("odešli", "Ženy ", true, null).grammar);
    assertEquals("ŠLY", rank("ŠLI", "Dívky ", true, null).grammar);
    assertEquals("byly", rank("byli", "Děti ", true, null).grammar);

    SuggestionRanker.Result english = rank("is", "They ", true, null);
    assertArrayEquals(new String[]{"are", "is"}, english.choices);
    assertEquals("are", SpaceAutocorrect.choose(true, true, "is", english));
    assertArrayEquals(new String[]{"are"}, rank("are", "They ", true, null).choices);
    assertEquals("am", rank("are", "I ", true, null).grammar);
    assertEquals("is", rank("are", "She ", true, null).grammar);
    assertNull(rank("is", "What they ", true, null).grammar);

    FakeDictionary englishDictionary = new FakeDictionary();
    englishDictionary.matches.put("is", entry("is"));
    assertEquals("přišly", rank("přišli", "Děti ", true, englishDictionary).grammar);
    FakeDictionary czechDictionary = new FakeDictionary();
    czechDictionary.matches.put("přišli", entry("přišli"));
    assertEquals("are", rank("is", "They ", true, czechDictionary).grammar);
  }

  @Test
  public void exactCzechAccentsAreLookedUpFirstAndProtected()
  {
    for (String word : new String[]{"řada", "ráda", "být", "kůň"})
    {
      FakeDictionary dictionary = new FakeDictionary();
      dictionary.matches.put(word, entry(word));
      dictionary.matches.put("rada", entry("rada"));
      dictionary.nearby = Arrays.asList(entry("rada"), entry("byl"), entry("kun"));
      SuggestionRanker.Result result = rank(word, "", true, dictionary);
      assertArrayEquals(new String[]{word}, result.choices);
      assertEquals(Collections.singletonList(word), dictionary.finds);
      assertNull(SpaceAutocorrect.choose(true, true, word, result));
    }

    FakeDictionary dictionary = new FakeDictionary();
    dictionary.matches.put("caj", entry("čaj"));
    dictionary.nearby = Arrays.asList(entry("čaj"), entry("čaj"));
    SuggestionRanker.Result result = rank("caj", "", true, dictionary);
    assertArrayEquals(new String[]{"čaj", "caj"}, result.choices);
    assertNull(SpaceAutocorrect.choose(true, true, "caj", result));
  }

  @Test
  public void distanceSearchAcceptsCanonicalAliasWithOneBaseLetterChange()
  {
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.nearby = Arrays.asList(entry("pokaženo"), entry("pokaženo"), entry("porazena"));
    assertArrayEquals(new String[]{"pokaženo", "pojazeno"},
        rank("pojazeno", "", false, dictionary).choices);
  }

  @Test
  public void touchProbeFindsAnAccentedAliasAndKeepsItTapOnly()
  {
    String typed = "pojazeno";
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.matches.put("pokazeno", entry("pokaženo"));
    WordTouchEvidence nearK = TestUtils.letterTap(typed, 2, 99f, 'h', 'k');
    SuggestionRanker.Result result = SuggestionRanker.rank(typed, "", true,
        dictionary, nearK, null);

    assertTrue(dictionary.finds.contains("pokazeno"));
    assertArrayEquals(new String[]{"pokaženo", typed}, result.choices);
    assertTrue(result.spelling.get(0).touch > .75f);
    assertNull(SpaceAutocorrect.choose(true, true, typed, result));
  }

  @Test
  public void anEdgeTapPromotesTheCorrespondingBaseLetterCorrection()
  {
    String typed = "pojazeno";
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.nearby = Arrays.asList(new SuggestionRanker.Entry("považeno", 15),
        new SuggestionRanker.Entry("pokaženo", 12));

    // Simulate a remapped V–J–K row, then move from the J center toward K.
    WordTouchEvidence center = TestUtils.letterTap(typed, 2, 50f, 'v', 'k');
    WordTouchEvidence nearK = TestUtils.letterTap(typed, 2, 99f, 'v', 'k');
    assertArrayEquals(new String[]{"považeno", "pokaženo", typed},
        SuggestionRanker.rank(typed, "", false, dictionary, center, null).choices);
    assertArrayEquals(new String[]{"pokaženo", "považeno", typed},
        SuggestionRanker.rank(typed, "", false, dictionary, nearK, null).choices);
  }

  @Test
  public void combinedCorrectionsPreserveAccentsAlreadyTyped()
  {
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.nearby = Arrays.asList(entry("pokaženo"), entry("pókaženo"));
    assertArrayEquals(new String[]{"pókaženo", "pójazeno"},
        rank("pójazeno", "", false, dictionary).choices);
  }

  @Test
  public void shortMisspellingsCanOfferCorrectionsWithoutCompleting()
  {
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.matches.put("to", entry("to"));
    assertArrayEquals(new String[]{"to", "ot"}, rank("ot", "", true, dictionary).choices);
    SuggestionRanker.Spelling nearKey = new SuggestionRanker.Spelling("to", 15, .95f, 0);
    assertNull(SpaceAutocorrect.choose(true, true, "tp", spellings(nearKey)));
  }

  @Test
  public void longCompletionsAreLastAndDisappearWhenLeavingTheWord()
  {
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.nearby = Arrays.asList(entry("pravděpd"), entry("pravděpod"),
        entry("pravděpodobně"));
    dictionary.completions = Arrays.asList(entry("pravděpod"), entry("pravděpodobně"),
        entry("pravděpodobně"), entry("další slovo"));

    assertArrayEquals(new String[]{"pravděpd", "pravděpodobně", "pravděpo"},
        rank("pravděpo", "", true, dictionary).choices);
    assertArrayEquals(new String[]{"pravděpd", "pravděpo"},
        rank("pravděpo", "", false, dictionary).choices);
    assertArrayEquals(new String[]{"pravd"}, rank("pravd", "", true, dictionary).choices);
    assertArrayEquals(new String[]{"d"}, rank("d", "Děti přišli ", true, dictionary).choices);
    assertNull(SpaceAutocorrect.choose(true, true, "pravděpo",
        rank("pravděpo", "", true, dictionary)));
  }

  @Test
  public void retainsUndoAndLiteralWithoutDuplicates()
  {
    FakeDictionary dictionary = new FakeDictionary();
    dictionary.nearby = Arrays.asList(entry("přišli"), entry("přišli"));
    SuggestionRanker.Result result = SuggestionRanker.rank("přišly", "Děti ", false,
        dictionary, WordTouchEvidence.EMPTY, "přišli");
    assertArrayEquals(new String[]{"přišli", "přišly"}, result.choices);
  }

  @Test
  public void requiresStrongTouchEvidenceAndNoCloseRunnerUpForSpellingOnSpace()
  {
    SuggestionRanker.Spelling nearH = new SuggestionRanker.Spelling("ahoj", 10, .79f, 0);
    SuggestionRanker.Spelling centerG = new SuggestionRanker.Spelling("ahoj", 10, .33f, 0);
    SuggestionRanker.Spelling competitor = new SuggestionRanker.Spelling("afoj", 13, .70f, 0);

    assertTrue(nearH.score > centerG.score);
    assertEquals("ahoj", SpaceAutocorrect.choose(true, true, "agoj", spellings(nearH)));
    assertNull(SpaceAutocorrect.choose(true, true, "agoj", spellings(centerG)));
    assertNull(SpaceAutocorrect.choose(true, true, "agoj", spellings(nearH, competitor)));
    assertNull(SpaceAutocorrect.choose(true, true, "ágój", spellings(nearH)));
  }

  @Test
  public void lateResultCannotRestoreCandidatesFromPreviousWord()
  {
    Queue<Runnable> worker = new ArrayDeque<>();
    Queue<Runnable> ui = new ArrayDeque<>();
    List<String> shown = new ArrayList<>();
    SuggestionRequests requests = new SuggestionRequests(worker::add, ui::add);
    requests.submit(request("přišli", "Děti ", shown));
    worker.remove().run();

    requests.submit(request("d", "Děti přišli ", shown));
    ui.remove().run(); // The previous correction arrived after the focus changed.
    assertTrue(shown.isEmpty());
    worker.remove().run();
    ui.remove().run();
    assertEquals(Collections.singletonList("d"), shown);

    requests.submit(request("přišli", "Děti ", shown));
    worker.remove().run();
    requests.cancel(); // The user switched fields or closed the keyboard.
    ui.remove().run();
    assertEquals(Collections.singletonList("d"), shown);
  }

  private static SuggestionRanker.Result rank(String word, String before, boolean complete,
      FakeDictionary dictionary)
  {
    return SuggestionRanker.rank(word, before, complete, dictionary,
        WordTouchEvidence.EMPTY, null);
  }

  private static SuggestionRanker.Entry entry(String word)
  {
    return new SuggestionRanker.Entry(word, 12);
  }

  private static SuggestionRanker.Result spellings(SuggestionRanker.Spelling... spellings)
  {
    return new SuggestionRanker.Result(new String[0], null, Arrays.asList(spellings));
  }

  private static SuggestionRequests.Request request(String word, String before, List<String> shown)
  {
    return new SuggestionRequests.Request()
    {
      @Override public SuggestionRanker.Result compute() { return rank(word, before, true, null); }
      @Override public void publish(SuggestionRanker.Result result) { shown.add(result.choices[0]); }
    };
  }

  private static final class FakeDictionary implements SuggestionRanker.Dictionary
  {
    final List<String> finds = new ArrayList<>();
    final Map<String, SuggestionRanker.Entry> matches = new HashMap<>();
    List<SuggestionRanker.Entry> nearby = Collections.emptyList();
    List<SuggestionRanker.Entry> completions = Collections.emptyList();

    @Override public SuggestionRanker.Entry find(String query)
    {
      finds.add(query);
      return matches.get(query);
    }

    @Override public List<SuggestionRanker.Entry> nearby(String query) { return nearby; }
    @Override public List<SuggestionRanker.Entry> completions(String query) { return completions; }
  }
}
