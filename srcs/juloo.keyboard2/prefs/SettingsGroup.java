package juloo.keyboard2.prefs;

import android.content.Context;
import android.preference.PreferenceGroup;
import android.util.AttributeSet;
import juloo.keyboard2.R;

/** An inline settings group whose children can include native preference categories. */
public final class SettingsGroup extends PreferenceGroup
{
  public SettingsGroup(Context context, AttributeSet attrs)
  {
    super(context, attrs);
    setLayoutResource(R.layout.pref_settings_group);
    setSelectable(false);
  }
}
