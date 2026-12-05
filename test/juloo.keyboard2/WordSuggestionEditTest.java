package juloo.keyboard2;

import android.view.inputmethod.InputConnection;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class WordSuggestionEditTest
{
  @Test
  public void replacesValidatedWordWithoutAbsoluteSelection()
  {
    Editor editor = new Editor("Děti přišli.  Muži", "Děti přišli".length());
    assertTrue(KeyEventHandler.replace_text_before_caret(editor.connection(), "přišli", "přišly", false));
    assertEquals("Děti přišly.  Muži", editor.text);
    assertEquals("Děti přišly".length(), editor.cursor);
    assertEquals(Arrays.asList("beginBatchEdit", "deleteSurroundingText", "commitText", "endBatchEdit"),
        editor.calls);
  }

  @Test
  public void replacesSentenceWithoutAbsoluteSelectionAndKeepsBothTrailingSpaces()
  {
    String text = "Muži už přišli. Děti už přišli.  Je večer.";
    Editor editor = new Editor(text, text.indexOf("Je večer.") - 1);
    SentenceTarget target = SentenceTarget.find(text, 0, editor.cursor, true);

    assertTrue(KeyEventHandler.replace_sentence_before_caret(
        editor.connection(), target, "Děti už odešly.", false));
    assertEquals("Muži už přišli. Děti už odešly.  Je večer.", editor.text);
    assertEquals("Muži už přišli. Děti už odešly. ".length(), editor.cursor);
    assertEquals(Arrays.asList("beginBatchEdit", "deleteSurroundingText", "commitText", "endBatchEdit"),
        editor.calls);
  }

  @Test
  public void expandsAndUndoesAMultilineShortcutBeforeExistingText()
  {
    Editor editor = new Editor("Send adr to me.", "Send adr".length());
    TextReplacementEdit edit = TextReplacementEdit.find(
        Collections.singletonMap("adr", new TextReplacements.Replacement("123 Main Street\nPrague", true)), ",",
        editor.text, 0, editor.cursor, true);
    assertNotNull(edit);
    assertTrue(KeyEventHandler.replace_text_before_caret(
        editor.connection(), edit.shortcut, edit.inserted, false));
    assertEquals("Send 123 Main Street\nPrague, to me.", editor.text);
    assertEquals(edit.cursor, editor.cursor);
    assertTrue(edit.matches(editor.text, 0, editor.cursor));

    assertTrue(KeyEventHandler.replace_text_before_caret(
        editor.connection(), edit.inserted, edit.restored, false));
    assertEquals("Send adr, to me.", editor.text);
    assertEquals("Send adr,".length(), editor.cursor);
    assertFalse(edit.matches(editor.text, 0, editor.cursor));
  }

  @Test
  public void undoRestoresTheShortcutAndSpaceWithEitherSpacingSetting()
  {
    for (boolean appendSpace : new boolean[] {false, true})
    {
      Editor editor = new Editor("ss", 2);
      InputConnection conn = editor.connection();
      TextReplacementEdit edit = TextReplacementEdit.find(
          Collections.singletonMap("ss", new TextReplacements.Replacement(":-)", appendSpace)),
          " ", editor.text, 0, editor.cursor, true);
      assertNotNull(edit);
      assertTrue(KeyEventHandler.replace_text_before_caret(conn, edit.shortcut, edit.inserted, false));
      assertEquals(appendSpace ? ":-) " : ":-)", editor.text);
      assertTrue(edit.matches(editor.text, 0, editor.cursor));

      assertTrue(KeyEventHandler.replace_text_before_caret(conn, edit.inserted, edit.restored, false));
      assertEquals("ss ", editor.text);
      assertEquals(3, editor.cursor);
      assertTrue(conn.commitText("hello", 1));
      assertEquals("ss hello", editor.text);
    }
  }

  @Test
  public void neverCommitsWhenTheEditorRejectsDeletion()
  {
    Editor editor = new Editor("pojazeno", 8);
    editor.rejectDeletion = true;
    assertFalse(KeyEventHandler.replace_text_before_caret(editor.connection(), "pojazeno", "pokaženo", false));
    assertEquals("pojazeno", editor.text);
    assertEquals(Arrays.asList("beginBatchEdit", "deleteSurroundingText", "endBatchEdit"), editor.calls);
  }

  @Test
  public void restoresOriginalWhenReplacementCannotBeCommitted()
  {
    Editor editor = new Editor("pojazeno!", 8);
    editor.rejectFirstCommit = true;
    assertFalse(KeyEventHandler.replace_text_before_caret(editor.connection(), "pojazeno", "pokaženo", false));
    assertEquals("pojazeno!", editor.text);
    assertEquals(8, editor.cursor);
    assertEquals(Arrays.asList("beginBatchEdit", "deleteSurroundingText", "commitText", "commitText",
        "endBatchEdit"), editor.calls);
  }

  @Test
  public void finishesComposingBeforeDeletingTheWord()
  {
    Editor editor = new Editor("pojazeno", 8);
    assertTrue(KeyEventHandler.replace_text_before_caret(editor.connection(), "pojazeno", "pokaženo", true));
    assertEquals("pokaženo", editor.text);
    assertEquals(Arrays.asList("beginBatchEdit", "finishComposingText", "deleteSurroundingText",
        "commitText", "endBatchEdit"), editor.calls);
  }

  private static final class Editor
  {
    String text;
    int cursor;
    boolean rejectDeletion;
    boolean rejectFirstCommit;
    final List<String> calls = new ArrayList<>();

    Editor(String text, int cursor)
    {
      this.text = text;
      this.cursor = cursor;
    }

    InputConnection connection()
    {
      return (InputConnection)Proxy.newProxyInstance(InputConnection.class.getClassLoader(),
          new Class<?>[]{InputConnection.class}, (proxy, method, args) -> {
            String name = method.getName();
            calls.add(name);
            switch (name)
            {
              case "beginBatchEdit":
              case "endBatchEdit":
              case "finishComposingText":
                return true;
              case "deleteSurroundingText":
                if (rejectDeletion)
                  return false;
                int start = cursor - (int)args[0];
                text = text.substring(0, start) + text.substring(cursor + (int)args[1]);
                cursor = start;
                return true;
              case "commitText":
                if (rejectFirstCommit)
                {
                  rejectFirstCommit = false;
                  return false;
                }
                String insertion = args[0].toString();
                text = text.substring(0, cursor) + insertion + text.substring(cursor);
                cursor += insertion.length();
                return true;
              default:
                throw new AssertionError("Unexpected editor command: " + name);
            }
          });
    }
  }
}
