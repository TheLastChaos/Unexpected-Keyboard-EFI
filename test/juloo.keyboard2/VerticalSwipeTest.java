package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static juloo.keyboard2.Pointers.classifySimpleTouch;

public final class VerticalSwipeTest
{
  private static final float THRESHOLD = 20f;

  @Test
  public void acceptsBothVerticalDirectionsWithThumbDrift()
  {
    assertEquals(Pointers.SimpleTouch.VerticalSwipe, classifySimpleTouch(16f, -24f, THRESHOLD));
    assertEquals(Pointers.SimpleTouch.VerticalSwipe, classifySimpleTouch(-16f, 24f, THRESHOLD));
  }

  @Test
  public void keepsSmallMovementAsATap()
  {
    assertEquals(Pointers.SimpleTouch.Tap, classifySimpleTouch(9f, -18f, THRESHOLD));
    assertEquals(Pointers.SimpleTouch.Tap, classifySimpleTouch(0f, 0f, THRESHOLD));
  }

  @Test
  public void rejectsHorizontalDragsWithSomeVerticalMovement()
  {
    assertEquals(Pointers.SimpleTouch.Drag, classifySimpleTouch(-32f, 21f, THRESHOLD));
    assertEquals(Pointers.SimpleTouch.Drag, classifySimpleTouch(32f, -21f, THRESHOLD));
  }
}
