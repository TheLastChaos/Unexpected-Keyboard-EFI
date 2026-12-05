package juloo.keyboard2.prefs;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class LayoutsPreferenceTest
{
  @Test
  public void simpleLayoutsAppearBeforeTheHeaderAndKeepTheirResourceIndices()
  {
    assertEquals(Arrays.asList(3, 5, 6, 2, -1, 0, 1, 4, 7),
        LayoutsPreference.picker_order(Arrays.asList(
            "system", "latn_qwerty_us", "latn_qwerty_en_simple", "latn_qwerty_cs_en",
            "latn_qwerty_cz", "latn_qwerty_cs_en_simple", "latn_qwertz_en_simple", "custom")));
  }
}
