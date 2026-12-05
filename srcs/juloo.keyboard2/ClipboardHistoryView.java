package juloo.keyboard2;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;

public final class ClipboardHistoryView extends NonScrollListView
  implements ClipboardHistoryService.OnClipboardHistoryChange
{
  private List<String> _history = Collections.emptyList();
  private final ClipboardHistoryService _service;
  private final ClipboardEntriesAdapter _adapter;

  public ClipboardHistoryView(Context ctx, AttributeSet attrs)
  {
    super(ctx, attrs);
    _adapter = new ClipboardEntriesAdapter();
    _service = ClipboardHistoryService.get_service(ctx);
  }

  private void pin_entry(String clip)
  {
    if (!_service.remove_history_entry(clip))
      return;
    ClipboardPinView pinView =
      (ClipboardPinView)((ViewGroup)getParent().getParent()).findViewById(R.id.clipboard_pin_view);
    pinView.add_entry(clip);
  }

  private void paste_entry(String clip)
  {
    update_data();
    if (_history.contains(clip))
      ClipboardHistoryService.paste(clip);
  }

  @Override
  public void on_clipboard_history_change()
  {
    update_data();
  }

  @Override
  protected void onAttachedToWindow()
  {
    super.onAttachedToWindow();
    setAdapter(_adapter);
    _service.set_on_clipboard_history_change(this);
    update_data();
  }

  @Override
  protected void onDetachedFromWindow()
  {
    _service.remove_on_clipboard_history_change(this);
    _history = Collections.emptyList();
    setAdapter(null);
    super.onDetachedFromWindow();
  }

  @Override
  protected void onWindowVisibilityChanged(int visibility)
  {
    super.onWindowVisibilityChanged(visibility);
    if (visibility == View.VISIBLE && isAttachedToWindow())
      update_data();
  }

  private void update_data()
  {
    _history = _service.clear_expired_and_get_history();
    _adapter.notifyDataSetChanged();
    invalidate();
  }

  private final class ClipboardEntriesAdapter extends BaseAdapter
  {
    @Override
    public int getCount() { return _history.size(); }
    @Override
    public Object getItem(int pos) { return _history.get(pos); }
    @Override
    public long getItemId(int pos) { return pos; }

    @Override
    public View getView(int pos, View v, ViewGroup parent)
    {
      if (v == null)
        v = View.inflate(getContext(), R.layout.clipboard_history_entry, null);
      String clip = _history.get(pos);
      ((TextView)v.findViewById(R.id.clipboard_entry_text)).setText(clip);
      v.findViewById(R.id.clipboard_entry_addpin).setOnClickListener(view -> pin_entry(clip));
      v.findViewById(R.id.clipboard_entry_paste).setOnClickListener(view -> paste_entry(clip));
      return v;
    }
  }
}
