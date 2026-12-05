package juloo.keyboard2;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Recent text clips, most recent first. Timestamps use elapsed real time. */
final class ClipboardHistory
{
  static final int DEFAULT_LIMIT = 6;
  static final int MAX_LIMIT = 50;

  private final List<Entry> _entries = new ArrayList<>();

  boolean add(String content, long now)
  {
    if (content.isEmpty())
      return false;
    remove(content);
    _entries.add(0, new Entry(content, now));
    return true;
  }

  boolean remove(String content)
  {
    for (int i = 0; i < _entries.size(); i++)
    {
      if (_entries.get(i).content.equals(content))
      {
        _entries.remove(i);
        return true;
      }
    }
    return false;
  }

  boolean keepRecent(int limit, int durationMinutes, long now)
  {
    int previousSize = _entries.size();
    while (!_entries.isEmpty() && (_entries.size() > limit || expiryDelay(durationMinutes, now) == 0))
      _entries.remove(_entries.size() - 1);
    return previousSize != _entries.size();
  }

  /** Delay until the oldest entry expires, or -1 if nothing expires. */
  long expiryDelay(int durationMinutes, long now)
  {
    if (durationMinutes < 0 || _entries.isEmpty())
      return -1;
    long age = now - _entries.get(_entries.size() - 1).copiedAt;
    return Math.max(0, TimeUnit.MINUTES.toMillis(durationMinutes) - age);
  }

  List<String> snapshot()
  {
    List<String> contents = new ArrayList<>(_entries.size());
    for (Entry entry : _entries)
      contents.add(entry.content);
    return contents;
  }

  private static final class Entry
  {
    final String content;
    final long copiedAt;

    Entry(String content, long copiedAt)
    {
      this.content = content;
      this.copiedAt = copiedAt;
    }
  }
}
