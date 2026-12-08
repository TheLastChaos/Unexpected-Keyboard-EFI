package juloo.keyboard2;

import java.util.LinkedHashMap;
import java.util.Map;

/** Language choices in order of least to most recently used app. */
final class AppLanguageHistory
{
  private static final int CAPACITY = 20;
  private final Map<String, String> _choices = new LinkedHashMap<>();

  AppLanguageHistory(String stored)
  {
    for (String line : stored.split("\n"))
    {
      int separator = line.indexOf('\t');
      if (separator > 0)
        remember(line.substring(0, separator), line.substring(separator + 1));
    }
  }

  String get(String packageName)
  {
    return _choices.get(packageName);
  }

  void remember(String packageName, String choice)
  {
    if (packageName == null || packageName.isEmpty() || choice == null || choice.isEmpty())
      return;
    _choices.remove(packageName);
    _choices.put(packageName, choice);
    if (_choices.size() > CAPACITY)
      _choices.remove(_choices.keySet().iterator().next());
  }

  String serialize()
  {
    StringBuilder result = new StringBuilder();
    for (Map.Entry<String, String> entry : _choices.entrySet())
      result.append(entry.getKey()).append('\t').append(entry.getValue()).append('\n');
    return result.toString();
  }
}
