package juloo.keyboard2;

import android.view.inputmethod.InputConnection;
import java.lang.reflect.Proxy;
import org.junit.Test;
import static org.junit.Assert.*;

public class DictationEditorTest
{
  @Test public void showsInlineRevisionsAndFinalizesOnlyTheCurrentPhrase()
  {
    Field f = new Field("Muži přišli. Pak odešli.", "Muži přišli. ".length());
    f.editor.beginPhrase(false);
    assertTrue(f.editor.update("Děti při", false));
    assertEquals("Muži přišli. Děti při Pak odešli.", f.text);
    assertTrue(f.editor.update("Děti přišli", false));
    assertFalse(f.editor.update("Děti přišli", false));
    assertTrue(f.editor.update("Děti přišly.", true));
    assertEquals("Muži přišli. Děti přišly. Pak odešli.", f.text);
    assertEquals("Muži přišli. Děti přišly. ".length(), f.caret);
    assertEquals(-1, f.composition);
    assertFalse(f.editor.update("late duplicate", true));
  }

  @Test public void editingTheVisiblePartialProtectsItAndAllowsAnotherPhrase()
  {
    Field f = new Field("", 0);
    f.editor.beginPhrase(false);
    f.editor.update("Děti přišli", false);
    assertTrue(f.editor.beforeManualEdit());
    f.text = "Děti přišly";
    assertFalse(f.editor.update("Děti přišli.", true));
    f.editor.beginPhrase(false);
    assertTrue(f.editor.update("domů.", true));
    assertEquals("Děti přišly domů.", f.text);
  }

  @Test public void staleSelectionNotificationIsHarmlessButMovingTheCaretFreezesThePhrase()
  {
    Field f = new Field("Hello!", 5);
    f.editor.beginPhrase(false);
    f.editor.update("there", false);
    assertFalse(f.editor.selectionChanged(5, 5));
    f.editor.update("there again", false);
    f.caret = f.selection = 0;
    assertTrue(f.editor.selectionChanged(0, 0));
    assertFalse(f.editor.update("there again today", true));
    DictationEditor.Pending pending = f.editor.takePending();
    assertNotNull(pending);
    assertEquals("today", pending.text);
    assertFalse(pending.review);
    assertNull(f.editor.takePending());
    assertEquals("Hello there again!", f.text);
    assertEquals(0, f.caret);
    assertEquals(-1, f.composition);
  }

  @Test public void anExternalEditAtTheSameCaretCannotBeOverwritten()
  {
    Field f = new Field("Ahoj.", 4);
    f.editor.beginPhrase(false);
    f.editor.update("Jano", false);
    f.text = "Ahoj Hano.";
    assertFalse(f.editor.update("Jano!", true));
    assertEquals("Ahoj Hano.", f.text);

    f.caret = f.selection = 4;
    f.editor.beginPhrase(false);
    f.text = "Ahoj jinde.";
    assertFalse(f.editor.update("hlas", true));
    assertEquals("Ahoj jinde.", f.text);
  }

  @Test public void anUnavailableOrSelectedEditorAndClosedSessionIgnoreSpeech()
  {
    Field f = new Field("Existing text.", 4);
    f.selection = 0;
    f.editor.beginPhrase(false);
    assertFalse(f.editor.update("quiet", true));
    f.selection = f.caret;
    f.exposesContext = false;
    f.editor.beginPhrase(false);
    assertFalse(f.editor.update("quiet", true));
    f.exposesContext = true;
    f.editor.beginPhrase(false);
    f.editor.close();
    f.editor.beginPhrase(false);
    assertFalse(f.editor.update("late", true));
    assertEquals("Existing text.", f.text);
  }

  @Test public void lossOfComposingSpanDoesNotDuplicateText()
  {
    Field f = new Field("Say (", 5);
    f.editor.beginPhrase(false);
    f.editor.update("hello", false);
    f.composition = -1;
    f.editor.update("hello there", false);
    f.editor.update("hello there)", true);
    assertEquals("Say (hello there)", f.text);
    f.editor.beginPhrase(false);
    f.editor.update("!", true);
    assertEquals("Say (hello there)!", f.text);
  }

  @Test public void emptyFinalRemovesOnlyNoiseInTheValidatedPartial()
  {
    Field f = new Field("Existing", 8);
    f.editor.beginPhrase(false);
    f.editor.update("noise", false);
    f.editor.update("", true);
    assertEquals("Existing", f.text);
    assertEquals(8, f.caret);
  }

  @Test public void failedFinalCommitRestoresTheVisibleHypothesis()
  {
    Field f = new Field("", 0);
    f.editor.beginPhrase(false);
    f.editor.update("partial", false);
    f.rejectNextCommit = true;
    assertFalse(f.editor.update("final", true));
    assertEquals("partial", f.text);
  }

  @Test public void aCaretMoveBeforeQueuedSpeechOnsetIsDetectedEvenBetweenPhrases()
  {
    Field f = new Field("word", 4);
    f.editor.beginPhrase(false);
    f.editor.update("one", true);
    assertFalse(f.editor.selectionChanged(4, 4));
    assertFalse(f.editor.selectionChanged(8, 8));
    f.caret = f.selection = 0;
    assertTrue(f.editor.selectionChanged(0, 0));
    assertFalse(f.editor.selectionChanged(0, 0));
    f.editor.beginPhrase(true);
    assertFalse(f.editor.update("two", true));
    assertEquals("two", f.editor.takePending().text);
    assertEquals("word one", f.text);
  }

  @Test public void speechHeardWhileTheFirstDecodeWasQueuedIsOfferedAtTheCurrentCaret()
  {
    Field f = new Field("I typed", 7);
    f.editor.beginPhrase(true);
    assertFalse(f.editor.update("I was", false));
    assertFalse(f.editor.update("I was speaking.", true));
    assertEquals("I typed", f.text);
    DictationEditor.Pending pending = f.editor.takePending();
    assertNotNull(pending);
    assertFalse(pending.review);
    assertEquals("I was speaking.", pending.text);
    f.caret = f.selection = 0;
    assertTrue(f.editor.insertPending(pending.text));
    assertEquals("I was speaking. I typed", f.text);
  }

  @Test public void aCorrectionAndContinuedSpeechYieldOnlyNewWords()
  {
    Field f = new Field("", 0);
    f.editor.beginPhrase(false);
    f.editor.update("děti přišli", false);
    f.editor.beforeManualEdit();
    f.text = "Děti přišly";
    assertFalse(f.editor.update("Děti přišli, domů ze školy.", true));
    DictationEditor.Pending pending = f.editor.takePending();
    assertNotNull(pending);
    assertFalse(pending.review);
    assertEquals("domů ze školy.", pending.text);
    assertTrue(f.editor.insertPending(pending.text));
    assertEquals("Děti přišly domů ze školy.", f.text);
  }

  @Test public void aRevisedPrefixIsOfferedOnlyForReviewAndNeverOverwritesAnEdit()
  {
    Field f = new Field("", 0);
    f.editor.beginPhrase(false);
    f.editor.update("order a red", false);
    f.editor.beforeManualEdit();
    f.text = "order a blue";
    f.caret = f.selection = f.text.length();
    assertFalse(f.editor.update("order a rare book", true));
    DictationEditor.Pending pending = f.editor.takePending();
    assertNotNull(pending);
    assertTrue(pending.review);
    assertEquals("order a rare book", pending.text);
    assertEquals("order a blue", f.text);
    f.selection = 0;
    assertFalse(f.editor.insertPending("book"));
    assertEquals("order a blue", f.text);
    f.selection = f.caret;
    assertTrue(f.editor.insertPending("book"));
    assertEquals("order a blue book", f.text);
  }

  @Test public void anAlreadySeenFinalAddsNothingAfterUserIntervention()
  {
    Field f = new Field("", 0);
    f.editor.beginPhrase(false);
    f.editor.update("dobré ráno", false);
    f.editor.beforeManualEdit();
    assertFalse(f.editor.update("Dobré ráno!", true));
    assertNull(f.editor.takePending());
  }

  @Test public void sameFieldReconnectOffersOnlyTheUnfinishedSuffixOnTheNewConnection()
  {
    Field old = new Field("", 0);
    Field next = new Field("Děti přišly", "Děti přišly".length());
    DictationEditor live = new DictationEditor(old.connection, (conn, before, after) ->
        (conn == old.connection ? old : next).read(conn, before, after));
    live.beginPhrase(false);
    live.update("Děti přišli", false);
    live.reconnect(next.connection);
    assertEquals(-1, old.composition);
    assertFalse(live.update("Děti přišli domů.", true));
    assertEquals("Děti přišly", next.text);
    DictationEditor.Pending pending = live.takePending();
    assertNotNull(pending);
    assertFalse(pending.review);
    assertEquals("domů.", pending.text);
    assertTrue(live.insertPending(pending.text));
    assertEquals("Děti přišly domů.", next.text);
    assertEquals("Děti přišli", old.text);
  }

  private static final class Field
  {
    String text;
    int caret, selection, composition = -1;
    boolean exposesContext = true, rejectNextCommit;
    final InputConnection connection;
    final DictationEditor editor;

    Field(String text, int caret)
    {
      this.text = text;
      this.selection = this.caret = caret;
      connection = (InputConnection)Proxy.newProxyInstance(InputConnection.class.getClassLoader(),
          new Class<?>[]{InputConnection.class}, (proxy, method, args) -> {
            switch (method.getName())
            {
              case "beginBatchEdit":
              case "endBatchEdit":
                return true;
              case "finishComposingText":
                composition = -1;
                return true;
              case "deleteSurroundingText":
                int start = this.caret - (int)args[0];
                this.text = this.text.substring(0, start) + this.text.substring(this.caret + (int)args[1]);
                this.caret = selection = start;
                return true;
              case "setComposingText":
              case "commitText":
                boolean provisional = method.getName().equals("setComposingText");
                if (!provisional && rejectNextCommit)
                {
                  rejectNextCommit = false;
                  return false;
                }
                int left = composition == -1 ? this.caret : composition;
                String inserted = args[0].toString();
                this.text = this.text.substring(0, left) + inserted + this.text.substring(this.caret);
                composition = provisional ? left : -1;
                this.caret = selection = left + inserted.length();
                return true;
              default:
                throw new AssertionError(method.getName());
            }
          });
      editor = new DictationEditor(connection, this::read);
    }

    KeyEventHandler.CursorText read(InputConnection ignored, int before, int after)
    {
      int start = Math.max(0, caret - before);
      int end = Math.min(text.length(), caret + after);
      return !exposesContext || caret != selection ? null : KeyEventHandler.CursorText.from(
          text.substring(start, end), caret - start, selection - start, start, true);
    }
  }
}
