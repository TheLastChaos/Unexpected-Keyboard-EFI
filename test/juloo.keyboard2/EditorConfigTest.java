package juloo.keyboard2;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import org.junit.Test;
import static org.junit.Assert.*;

public class EditorConfigTest
{
  @Test
  public void webEditTextSupportsBothSuggestionActions()
  {
    int web = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
    boolean fallback = EditorConfig.shouldUseCursorFallback(web, "test.web.editor");
    assertFalse(fallback);
    assertTrue(EditorConfig.supportsSentenceCorrection(web, 0, true, fallback));
    assertFalse(EditorConfig.supportsSentenceCorrection(web, 0, false, fallback));
  }

  @Test
  public void usesTheSameAutoCorrectionExceptionAsTheWordBar()
  {
    int plain = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
      | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT;
    assertTrue(EditorConfig.supportsSentenceCorrection(plain, 0, true, false));
  }

  @Test
  public void textReplacementsWorkInOrdinaryTextAndRespectPrivateEditors()
  {
    int plain = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    int password = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    assertTrue(EditorConfig.supportsTextReplacements(plain, 0, false));
    assertFalse(EditorConfig.supportsTextReplacements(plain,
        EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, false));
    assertFalse(EditorConfig.supportsTextReplacements(plain, 0, true));
    assertFalse(EditorConfig.supportsTextReplacements(password, 0, false));
    assertFalse(EditorConfig.supportsTextReplacements(InputType.TYPE_NULL, 0, false));
  }

  @Test
  public void addressFieldsSupportTextReplacementsWithoutSentenceCorrection()
  {
    int[] variations = {InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
      InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,
      InputType.TYPE_TEXT_VARIATION_URI};
    for (int variation : variations)
    {
      int field = InputType.TYPE_CLASS_TEXT | variation;
      assertTrue(EditorConfig.supportsTextReplacements(field, 0, false));
      assertFalse(EditorConfig.supportsSentenceCorrection(field, 0, true, false));
      assertFalse(EditorConfig.supportsTextReplacements(field,
          EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, false));
    }
  }

  @Test
  public void preservesPasswordAndEditorSpecificRestrictions()
  {
    int password = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
    int plain = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_NORMAL;
    int web = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
    assertTrue(EditorConfig.shouldUseCursorFallback(password, "test.web.editor"));
    assertTrue(EditorConfig.shouldUseCursorFallback(web, "com.foxdebug.acodefree"));
    assertTrue(EditorConfig.shouldUseCursorFallback(plain, "org.godotengine.editor.v4"));
    assertFalse(EditorConfig.supportsSentenceCorrection(password, 0, true, true));
    assertFalse(EditorConfig.supportsSentenceCorrection(plain,
        EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, true, false));
  }
}
