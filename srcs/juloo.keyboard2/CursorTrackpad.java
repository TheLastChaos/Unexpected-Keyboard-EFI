package juloo.keyboard2;

/** Turns movement within the keyboard surface into cursor steps. */
final class CursorTrackpad
{
  private final float _left, _top, _right, _bottom;
  private final float _step;
  private float _x, _y;
  private float _dx, _dy;
  private KeyValue.Slider _edgeDirection;

  CursorTrackpad(float x, float y, float step, float left, float top, float right, float bottom)
  {
    _left = left;
    _top = top;
    _right = right;
    _bottom = bottom;
    _step = Math.max(1f, step);
    _x = clamp(x, left, right);
    _y = clamp(y, top, bottom);
  }

  KeyValue move(float x, float y)
  {
    x = clamp(x, _left, _right);
    y = clamp(y, _top, _bottom);
    float dx = x - _x;
    float dy = y - _y;
    _x = x;
    _y = y;
    _dx += dx;
    _dy += dy;

    // Prefer the dominant direction so ordinary thumb drift doesn't move across lines.
    boolean vertical = Math.abs(_dy) > Math.abs(_dx);
    float distance = vertical ? _dy : _dx;
    int steps = (int)(distance / _step);
    if (_edgeDirection != null && !atEdge(_edgeDirection))
      _edgeDirection = null;
    // Keep repeating if the stationary finger generates tiny position fluctuations.
    if (Math.max(Math.abs(dx), Math.abs(dy)) >= _step / 4f)
    {
      boolean motionVertical = Math.abs(dy) > Math.abs(dx);
      KeyValue.Slider direction = direction(motionVertical, motionVertical ? dy : dx);
      _edgeDirection = atEdge(direction) ? direction : null;
    }
    if (steps == 0)
      return null;

    if (vertical)
    {
      _dy -= steps * _step;
      _dx = 0f;
    }
    else
    {
      _dx -= steps * _step;
      _dy = 0f;
    }
    KeyValue.Slider direction = direction(vertical, distance);
    if (atEdge(direction))
      _edgeDirection = direction;
    return KeyValue.sliderKey(direction, Math.abs(steps));
  }

  KeyValue.Slider edgeDirection()
  {
    return _edgeDirection;
  }

  private boolean atEdge(KeyValue.Slider direction)
  {
    float horizontal = Math.min(_step, (_right - _left) / 4f);
    float vertical = Math.min(_step, (_bottom - _top) / 4f);
    switch (direction)
    {
      case Cursor_left: return _x <= _left + horizontal;
      case Cursor_right: return _x >= _right - horizontal;
      case Cursor_up: return _y <= _top + vertical;
      case Cursor_down: return _y >= _bottom - vertical;
      default: return false;
    }
  }

  private static KeyValue.Slider direction(boolean vertical, float distance)
  {
    if (vertical)
      return distance < 0f ? KeyValue.Slider.Cursor_up : KeyValue.Slider.Cursor_down;
    return distance < 0f ? KeyValue.Slider.Cursor_left : KeyValue.Slider.Cursor_right;
  }

  private static float clamp(float value, float min, float max)
  {
    return Math.max(min, Math.min(value, max));
  }
}
