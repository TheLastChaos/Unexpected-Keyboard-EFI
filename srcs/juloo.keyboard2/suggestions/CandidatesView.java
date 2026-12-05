package juloo.keyboard2.suggestions;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.InputType;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import juloo.keyboard2.Config;
import juloo.keyboard2.KeyValue;
import juloo.keyboard2.Pointers;
import juloo.keyboard2.R;
import juloo.keyboard2.dict.SupportedDictionaries;

public class CandidatesView extends LinearLayout
{
  static final int NUM_CANDIDATES = 4;
  private static final int WIDE_MIN_WIDTH_DP = 560;
  private static final int[] WORD_ROW_ORDER = {2, 0, 1};

  public interface SentenceApply
  {
    void apply(String replacement);
  }

  private final List<SentenceRow> _sentenceRows = new ArrayList<>();
  private LinearLayout _sentenceArea;
  private View _separator;
  private final Paint _rowSeparatorPaint = new Paint();
  private SentenceApply _applySentence;
  private Runnable _sentenceWidthChangeListener;
  private final Runnable _reportSentenceWidthChange = () -> {
    if (_sentenceWidthChangeListener != null)
      _sentenceWidthChangeListener.run();
  };
  private boolean _sentenceAreaEnabled;
  private boolean _measuredSentenceArea;
  private boolean _wideSentenceArea;
  private boolean _needsDictionary;
  private int _wordCount;
  private int _wordRowHeight;
  private float _textSizeSp = 14f;
  private int _controlGap;
  private int _smallGap;

  /** Candidates currently visible. Entries can be [null] when there are less
      than [NUM_CANDIDATES] suggestions.
      - Entries at indexes [0] to [2] are word suggestions.
      - Entry at index [3] is the emoji suggestion. */
  String[] _items = new String[NUM_CANDIDATES];

  /** Text views showing the candidates in [_items]. Text views visibility is
      set to [GONE] when there are less than [NUM_CANDIDATES] suggestions. */
  TextView[] _item_views = new TextView[NUM_CANDIDATES];

  /** Message when no dictionary is installed. Visible when no candidates are
      shown. Might be [null]. */
  View _status_no_dict = null;

  View _dictionary_switch_button;
  boolean should_show_dictionary_switch = false;

  TextView _lang_name_view;

  public CandidatesView(Context context, AttributeSet attrs)
  {
    super(context, attrs);
  }

  @Override
  protected void onFinishInflate()
  {
    super.onFinishInflate();
    setup_item_view(0, R.id.candidates_middle);
    setup_item_view(1, R.id.candidates_right);
    setup_item_view(2, R.id.candidates_left);
    setup_item_view(3, R.id.candidates_emoji);
    setup_dictionary_switch_button();
    _lang_name_view = (TextView)findViewById(R.id.candidates_lang_name);
    _sentenceArea = (LinearLayout)findViewById(R.id.candidates_sentence);
    _separator = findViewById(R.id.candidates_separator);
    _separator.setBackgroundColor(Color.BLACK);
    _rowSeparatorPaint.setColor(Color.BLACK);
    _controlGap = getResources().getDimensionPixelSize(R.dimen.candidates_gap);
    _smallGap = Math.max(1, dp(1));
    for (TextView view : _item_views)
    {
      view.setPaddingRelative(_controlGap, 0, _controlGap, 0);
      view.setIncludeFontPadding(false);
      view.setEllipsize(TextUtils.TruncateAt.END);
    }
  }

  public void setSentenceAreaEnabled(boolean enabled, int maxProposals)
  {
    int rows = enabled ? Math.max(1, maxProposals) : 0;
    if (_sentenceAreaEnabled == enabled && _sentenceRows.size() == rows)
      return;
    _sentenceAreaEnabled = enabled;
    _sentenceArea.setVisibility(enabled ? VISIBLE : GONE);
    _separator.setVisibility(enabled ? VISIBLE : GONE);
    while (_sentenceRows.size() < rows)
    {
      SentenceRow row = new SentenceRow();
      _sentenceRows.add(row);
      _sentenceArea.addView(row.scroll, new LinearLayout.LayoutParams(
          LayoutParams.MATCH_PARENT, 0, 1));
    }
    while (_sentenceRows.size() > rows)
    {
      SentenceRow row = _sentenceRows.remove(_sentenceRows.size() - 1);
      _sentenceArea.removeView(row.scroll);
    }
    setSentenceProposals(Collections.emptyList(), null);
    update_candidate_visibility();
    requestLayout();
  }

  /** A width change can invalidate a result that is still being computed. */
  public void setSentenceWidthChangeListener(Runnable listener)
  {
    _sentenceWidthChangeListener = listener;
  }

  public void setSentenceProposals(List<String> replacements, SentenceApply apply)
  {
    _applySentence = apply;
    for (int i = 0; i < _sentenceRows.size(); i++)
    {
      String proposal = apply == null || replacements == null || i >= replacements.size()
        ? null : replacements.get(i);
      _sentenceRows.get(i).setProposal(proposal);
    }
  }

  @Override
  protected void onDetachedFromWindow()
  {
    removeCallbacks(_reportSentenceWidthChange);
    super.onDetachedFromWindow();
  }

  @Override
  protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight)
  {
    super.onSizeChanged(width, height, oldWidth, oldHeight);
    if (oldWidth > 0 && width > 0 && width != oldWidth && _sentenceWidthChangeListener != null)
    {
      setSentenceProposals(Collections.emptyList(), null);
      removeCallbacks(_reportSentenceWidthChange);
      post(_reportSentenceWidthChange);
    }
  }

  public void set_candidates(Suggestions s)
  {
    _wordCount = s.count;
    for (int i = 0; i < Suggestions.MAX_COUNT; i++)
      _items[i] = (i < _wordCount) ? s.suggestions[i] : null;
    _items[3] = s.emoji_suggestion;
    for (int i = 0; i < _item_views.length; i++)
      _item_views[i].setText(_items[i]);
    update_candidate_visibility();
  }

  private void update_candidate_visibility()
  {
    for (int i = 0; i < _item_views.length; i++)
    {
      boolean visible = _items[i] != null && (!_sentenceAreaEnabled || i < Suggestions.MAX_COUNT);
      _item_views[i].setVisibility(visible ? VISIBLE : GONE);
    }
    boolean showStatus = _wordCount == 0 && _needsDictionary && _status_no_dict != null;
    if (_status_no_dict != null)
      _status_no_dict.setVisibility(showStatus ? VISIBLE : GONE);
    boolean showSwitch = should_show_dictionary_switch && _wordCount == 0;
    _dictionary_switch_button.setVisibility(showSwitch ? VISIBLE : GONE);
    _lang_name_view.setVisibility(showSwitch && !(_sentenceAreaEnabled && showStatus)
      ? VISIBLE : GONE);
  }

  void clear_candidates()
  {
    _wordCount = 0;
    for (int i = 0; i < _item_views.length; i++)
    {
      _items[i] = null;
      _item_views[i].setText(null);
    }
    update_candidate_visibility();
  }

  public void refresh_config(Config config)
  {
    _needsDictionary = config.current_dictionary == null;
    if (_needsDictionary)
      inflate_status_no_dict(config);
    should_show_dictionary_switch = config.should_show_dictionary_switch;
    clear_candidates();
    set_sizes(config);
    SupportedDictionaries sd = SupportedDictionaries.get(getResources());
    if (config.current_dictionary_name == null)
      _lang_name_view.setText(R.string.dictionary_switcher_title);
    else
      _lang_name_view.setText(
          sd.get_display_name(config.current_dictionary_name));
  }

  /** Size the panel from the selected font size independently of candidate text. */
  void set_sizes(Config config)
  {
    _textSizeSp = config.suggestion_text_size;
    for (TextView view : _item_views)
      view.setTextSize(TypedValue.COMPLEX_UNIT_SP, _textSizeSp);
    _lang_name_view.setTextSize(TypedValue.COMPLEX_UNIT_SP, _textSizeSp);
    if (_status_no_dict != null)
    {
      TextView label = _status_no_dict.findViewById(android.R.id.text1);
      label.setTextSize(TypedValue.COMPLEX_UNIT_SP, _textSizeSp);
    }
    for (SentenceRow row : _sentenceRows)
      row.setTextSize(_textSizeSp);
    _wordRowHeight = _item_views[0].getLineHeight() + _smallGap * 4;
    _dictionary_switch_button.getLayoutParams().height = Math.min(_wordRowHeight,
        getResources().getDimensionPixelSize(R.dimen.candidates_btn_width));
    requestLayout();
  }

  @Override
  protected void onMeasure(int widthSpec, int heightSpec)
  {
    int width = MeasureSpec.getSize(widthSpec);
    _measuredSentenceArea = _sentenceAreaEnabled && width > 0;
    if (!_measuredSentenceArea)
    {
      int legacyHeightSpec = _wordRowHeight == 0 ? heightSpec
        : MeasureSpec.makeMeasureSpec(resolveSize(_wordRowHeight, heightSpec), MeasureSpec.EXACTLY);
      super.onMeasure(widthSpec, legacyHeightSpec);
      return;
    }

    _wideSentenceArea = width - getPaddingLeft() - getPaddingRight() >= dp(WIDE_MIN_WIDTH_DP);
    int sentenceRows = _sentenceRows.size();
    int rows = _wideSentenceArea ? Math.max(Suggestions.MAX_COUNT, sentenceRows) : sentenceRows + 1;
    int desired = rows * Math.max(1, _wordRowHeight) + getPaddingTop() + getPaddingBottom()
      + (_wideSentenceArea ? 0 : _smallGap);
    int height = resolveSize(desired, heightSpec);
    setMeasuredDimension(width, height);
    arrange_sentence_area(width, height, true);
  }

  @Override
  protected void onLayout(boolean changed, int left, int top, int right, int bottom)
  {
    if (_measuredSentenceArea)
      arrange_sentence_area(right - left, bottom - top, false);
    else
      super.onLayout(changed, left, top, right, bottom);
  }

  @Override
  protected void dispatchDraw(Canvas canvas)
  {
    super.dispatchDraw(canvas);
    if (!_measuredSentenceArea)
      return;

    for (int i = 1; i < _sentenceRows.size(); i++)
      draw_row_separator(canvas, _sentenceRows.get(i - 1).scroll, _sentenceRows.get(i).scroll,
          _sentenceArea.getLeft(), _sentenceArea.getTop());

    if (_wideSentenceArea)
      for (int i = 1; i < _wordCount; i++)
        draw_row_separator(canvas, _item_views[i - 1], _item_views[i], 0, 0);
  }

  private void draw_row_separator(Canvas canvas, View above, View below, int xOffset, int yOffset)
  {
    if (above.getVisibility() != VISIBLE || below.getVisibility() != VISIBLE)
      return;

    int rowBoundary = (above.getBottom() + below.getTop()) / 2 + yOffset;
    canvas.drawRect(below.getLeft() + xOffset, rowBoundary - _smallGap,
        below.getRight() + xOffset, rowBoundary, _rowSeparatorPaint);
  }

  private void arrange_sentence_area(int width, int height, boolean measure)
  {
    int left = getPaddingLeft() + _controlGap;
    int right = Math.max(left, width - getPaddingRight());
    int top = getPaddingTop();
    int bottom = Math.max(top, height - getPaddingBottom());
    int sentenceRight = right;
    int sentenceBottom = bottom;
    int wordLeft = left;
    int wordTop = top;
    int rows = _sentenceRows.size();
    if (_wideSentenceArea)
    {
      sentenceRight = left + Math.round((right - left) * .70f);
      wordLeft = Math.min(right, sentenceRight + _smallGap + _controlGap);
      place(_separator, sentenceRight, top, sentenceRight + _smallGap, bottom, measure);
      sentenceRight = Math.max(left, sentenceRight - _controlGap);
    }
    else
    {
      sentenceBottom = top + Math.max(0, bottom - top - _smallGap) * rows / (rows + 1);
      wordTop = Math.min(bottom, sentenceBottom + _smallGap);
      place(_separator, left, sentenceBottom, right, wordTop, measure);
    }
    if (measure && rows > 0)
    {
      int widthPerSentence = sentenceRight - left;
      int heightPerSentence = Math.max(0, sentenceBottom - top) / rows;
      for (SentenceRow row : _sentenceRows)
        row.fit(widthPerSentence, heightPerSentence, _wideSentenceArea);
    }
    place(_sentenceArea, left, top, sentenceRight, sentenceBottom, measure);

    if (_wordCount == 0)
    {
      arrange_dictionary_controls(wordLeft, wordTop, right, bottom, measure);
      return;
    }
    for (int slot = 0; slot < Suggestions.MAX_COUNT; slot++)
    {
      if (_wideSentenceArea)
      {
        int start = wordTop + (bottom - wordTop) * slot / Suggestions.MAX_COUNT;
        int end = wordTop + (bottom - wordTop) * (slot + 1) / Suggestions.MAX_COUNT;
        place(_item_views[slot], wordLeft, start + _smallGap, right, end - _smallGap, measure);
      }
      else
      {
        int start = wordLeft + (right - wordLeft) * slot / Suggestions.MAX_COUNT;
        int end = wordLeft + (right - wordLeft) * (slot + 1) / Suggestions.MAX_COUNT;
        int gap = slot == Suggestions.MAX_COUNT - 1 ? 0 : _controlGap;
        place(_item_views[WORD_ROW_ORDER[slot]], start, wordTop + _smallGap,
            end - gap, bottom - _smallGap, measure);
      }
    }
  }

  private void arrange_dictionary_controls(int left, int top, int right, int bottom, boolean measure)
  {
    if (_dictionary_switch_button.getVisibility() == VISIBLE)
    {
      int size = Math.min(getResources().getDimensionPixelSize(R.dimen.candidates_btn_width),
          Math.min(right - left, bottom - top));
      int buttonTop = top + (bottom - top - size) / 2;
      place(_dictionary_switch_button, right - size, buttonTop, right, buttonTop + size, measure);
      right -= size + _smallGap;
    }
    View label = _status_no_dict != null && _status_no_dict.getVisibility() == VISIBLE
      ? _status_no_dict : _lang_name_view;
    place(label, left, top, right, bottom, measure);
  }

  private static void place(View child, int left, int top, int right, int bottom, boolean measure)
  {
    if (child.getVisibility() == GONE)
      return;
    right = Math.max(left, right);
    bottom = Math.max(top, bottom);
    if (measure)
      child.measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
          MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY));
    else
      child.layout(left, top, right, bottom);
  }

  private int dp(int value)
  {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  /** Horizontal scrolling exposes any text that cannot fit in a compact row. */
  private final class SentenceRow
  {
    final HorizontalScrollView scroll;
    final TextView label;
    String proposal;
    String pressedProposal;
    SentenceApply pressedApply;
    int fittedWidth = -1;
    int fittedHeight = -1;
    boolean wide;

    SentenceRow()
    {
      Context context = getContext();
      scroll = new HorizontalScrollView(context);
      scroll.setFillViewport(true);
      scroll.setHorizontalScrollBarEnabled(false);
      scroll.setHorizontalFadingEdgeEnabled(true);
      scroll.setVisibility(INVISIBLE);
      label = new TextView(context);
      label.setPaddingRelative(_controlGap, 0, _controlGap, 0);
      label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      label.setIncludeFontPadding(false);
      label.setBackgroundResource(R.drawable.suggestions_item_background);
      TypedValue color = new TypedValue();
      if (context.getTheme().resolveAttribute(R.attr.colorLabel, color, true))
        label.setTextColor(color.data);
      label.setTextSize(TypedValue.COMPLEX_UNIT_SP, _textSizeSp);
      label.setOnTouchListener((v, event) -> {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN)
        {
          pressedProposal = proposal;
          pressedApply = _applySentence;
        }
        else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL)
        {
          pressedProposal = null;
          pressedApply = null;
        }
        return false;
      });
      label.setOnClickListener(v -> {
        SentenceApply apply = _applySentence;
        boolean stillShown = pressedApply == null
          || (pressedApply == apply && proposal != null && proposal.equals(pressedProposal));
        pressedProposal = null;
        pressedApply = null;
        if (stillShown && apply != null && proposal != null)
          apply.apply(proposal);
      });
      label.setAccessibilityDelegate(new View.AccessibilityDelegate()
      {
        @Override
        public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info)
        {
          super.onInitializeAccessibilityNodeInfo(host, info);
          info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
          info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
              AccessibilityNodeInfo.ACTION_CLICK, context.getString(R.string.sentence_suggestion_apply)));
        }
      });
      scroll.addView(label, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT,
          LayoutParams.MATCH_PARENT));
    }

    void setProposal(String text)
    {
      if (TextUtils.equals(text, proposal))
        return;
      proposal = text;
      label.setText(text);
      scroll.setVisibility(text == null || text.isEmpty() ? INVISIBLE : VISIBLE);
      scroll.scrollTo(0, 0);
      fittedWidth = -1;
    }

    void setTextSize(float size)
    {
      label.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
      fittedWidth = -1;
    }

    void fit(int width, int height, boolean allowWrap)
    {
      if (width == fittedWidth && height == fittedHeight && allowWrap == wide)
        return;
      fittedWidth = width;
      fittedHeight = height;
      wide = allowWrap;
      int innerWidth = width - label.getPaddingLeft() - label.getPaddingRight();
      boolean wrap = false;
      if (allowWrap && proposal != null && innerWidth > 0 && height >= label.getLineHeight() * 2)
      {
        StaticLayout layout = new StaticLayout(proposal, label.getPaint(), innerWidth,
            Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
        wrap = layout.getHeight() <= height;
      }
      label.setSingleLine(!wrap);
      label.setMaxWidth(wrap ? width : Integer.MAX_VALUE);
    }
  }

  void inflate_status_no_dict(Config config)
  {
    if (_status_no_dict == null)
    {
      _status_no_dict = View.inflate(getContext(),
          R.layout.candidates_status_no_dict, null);
      addView(_status_no_dict);
    }
    Locale current_locale = (config.device_locales.default_ != null) ?
      Locale.forLanguageTag(config.device_locales.default_.lang_tag) : null;
    TextView tv = _status_no_dict.findViewById(android.R.id.text1);
    if (tv != null && current_locale != null)
      tv.setText(getResources().getString(
            R.string.candidates_status_click_to_install,
            current_locale.getDisplayName()));
    _status_no_dict.setVisibility(View.VISIBLE);
  }

  private void setup_item_view(final int item_index, int item_id)
  {
    TextView v = (TextView)findViewById(item_id);
    v.setOnClickListener(new View.OnClickListener()
        {
          @Override
          public void onClick(View _v)
          {
            String it = _items[item_index];
            if (it != null)
              Config.globalConfig().handler.suggestion_entered(it);
          }
        });
    v.setVisibility(View.GONE);
    _item_views[item_index] = v;
  }

  void setup_dictionary_switch_button()
  {
    _dictionary_switch_button = findViewById(R.id.dictionary_switch);
    _dictionary_switch_button.setOnClickListener(new View.OnClickListener()
        {
          @Override
          public void onClick(View _v)
          {
            Config.globalConfig().handler.key_up(
                KeyValue.getKeyByName("change_dictionary"),
                Pointers.Modifiers.EMPTY);
          }
        });
  }

  /** Whether the candidates view should be shown for a given editor. */
  public static boolean should_show(EditorInfo info)
  {
    int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
    int flags = info.inputType & InputType.TYPE_MASK_FLAGS;
    switch (info.inputType & InputType.TYPE_MASK_CLASS)
    {
      case InputType.TYPE_CLASS_TEXT:
        switch (variation)
        {
          case InputType.TYPE_TEXT_VARIATION_PASSWORD:
          case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
          case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
            return false;
          default:
            /* Editor requested that we don't show suggestions. Enable
               suggestions anyway when the flags [NO_SUGGESTIONS] and
               [AUTO_CORRECT] are present at the same time. This happens with
               Google Keep. */
            if ((flags &
                  (InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                   | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT))
                == InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
              return false;
            return true;
        }
      case InputType.TYPE_CLASS_NUMBER:
        // Beware of TYPE_NUMBER_VARIATION_PASSWORD
        return false;
      default: return false;
    }
  }
}
