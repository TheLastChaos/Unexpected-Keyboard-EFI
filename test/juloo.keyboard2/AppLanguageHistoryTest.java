package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class AppLanguageHistoryTest
{
  @Test
  public void restoresIndependentChoicesAndKeepsOnlyTwentyUniqueRecentApps()
  {
    AppLanguageHistory history = new AppLanguageHistory("");
    for (int i = 0; i < 20; i++)
      history.remember("app" + i, "en");
    history.remember("app0", "cs");
    history.remember("app20", "cs");

    AppLanguageHistory restored = new AppLanguageHistory(history.serialize());
    assertEquals("cs", restored.get("app0"));
    assertNull(restored.get("app1"));
    assertEquals("en", restored.get("app2"));
    assertEquals("cs", restored.get("app20"));

    restored.remember("app21", "en");
    assertNull(restored.get("app2"));
    assertEquals("cs", restored.get("app0"));
  }
}
