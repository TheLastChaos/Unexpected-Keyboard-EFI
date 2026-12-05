package juloo.keyboard2;

import org.junit.Test;
import static org.junit.Assert.*;

public class CursorTrackpadTest
{
  @Test
  public void movesInFourDirectionsWhileIgnoringSmallDrift()
  {
    CursorTrackpad pad = new CursorTrackpad(45, 45, 10, 0, 0, 100, 100);
    assertNull(pad.move(48, 47));
    assertStep(KeyValue.Slider.Cursor_right, 1, pad.move(62, 49));
    assertStep(KeyValue.Slider.Cursor_up, 2, pad.move(62, 28));
    assertStep(KeyValue.Slider.Cursor_left, 2, pad.move(40, 28));
    assertStep(KeyValue.Slider.Cursor_down, 2, pad.move(40, 54));
    assertNull(pad.edgeDirection());
  }

  @Test
  public void keepsAnOutwardDirectionAtTheEdgeUntilMovingInward()
  {
    CursorTrackpad pad = new CursorTrackpad(75, 50, 10, 0, 0, 100, 100);
    assertStep(KeyValue.Slider.Cursor_right, 2, pad.move(97, 50));
    assertEquals(KeyValue.Slider.Cursor_right, pad.edgeDirection());
    assertNull(pad.move(97, 50));
    assertNull(pad.move(96, 50));
    assertEquals(KeyValue.Slider.Cursor_right, pad.edgeDirection());
    assertNull(pad.move(92, 50));
    assertNull(pad.edgeDirection());
  }

  @Test
  public void usesKeyboardInsetsForVerticalEdgesAndClampsOverscroll()
  {
    CursorTrackpad pad = new CursorTrackpad(55, 85, 10, 10, 20, 100, 100);
    assertStep(KeyValue.Slider.Cursor_down, 1, pad.move(55, 140));
    assertEquals(KeyValue.Slider.Cursor_down, pad.edgeDirection());
    assertNull(pad.move(55, 145));
    assertEquals(KeyValue.Slider.Cursor_down, pad.edgeDirection());
    assertStep(KeyValue.Slider.Cursor_up, 7, pad.move(55, 0));
    assertEquals(KeyValue.Slider.Cursor_up, pad.edgeDirection());
  }

  private static void assertStep(KeyValue.Slider expected, int steps, KeyValue actual)
  {
    assertNotNull(actual);
    assertEquals(expected, actual.getSlider());
    assertEquals(steps, actual.getSliderRepeat());
  }
}
