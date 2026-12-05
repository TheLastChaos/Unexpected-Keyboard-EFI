package juloo.keyboard2;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardHistoryTest
{
  @Test
  public void countLimitKeepsNewestEntriesAndCanShrinkExistingHistory()
  {
    ClipboardHistory history = new ClipboardHistory();
    history.add("oldest", 0);
    history.add("older", 10);
    history.add("newest", 20);

    assertTrue(history.keepRecent(2, 5, 20));
    assertEquals(Arrays.asList("newest", "older"), history.snapshot());
    assertTrue(history.keepRecent(1, 5, 20));
    assertEquals(Collections.singletonList("newest"), history.snapshot());
  }

  @Test
  public void shorterRetentionExpiresExistingEntriesByTheirOriginalCopyTime()
  {
    ClipboardHistory history = new ClipboardHistory();
    history.add("first", 0);
    history.add("second", 30_000);
    assertFalse(history.keepRecent(6, 5, 60_000));
    assertTrue(history.keepRecent(6, 1, 60_000));
    assertEquals(Collections.singletonList("second"), history.snapshot());
    assertEquals(30_000, history.expiryDelay(1, 60_000));
    assertTrue(history.keepRecent(6, 1, 90_000));
    assertTrue(history.snapshot().isEmpty());
  }

  @Test
  public void untilAppStopsKeepsEntriesWithinTheLimitAndRecopyMovesToFront()
  {
    ClipboardHistory history = new ClipboardHistory();
    assertFalse(history.add("", 0));
    history.add("first", 0);
    history.add("second", 10);
    history.add("first", 20);

    assertFalse(history.keepRecent(2, -1, 90_000));
    assertEquals(Arrays.asList("first", "second"), history.snapshot());
    assertEquals(-1, history.expiryDelay(-1, 90_000));
    assertTrue(history.keepRecent(0, -1, 90_000));
    assertTrue(history.snapshot().isEmpty());
  }
}
