package juloo.keyboard2;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.IBinder;
import android.os.UserManager;
import android.text.InputType;
import android.util.Log;
import android.util.LogPrinter;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.NavigableMap;
import java.util.Set;
import juloo.cdict.Cdict;
import juloo.keyboard2.dict.Dictionaries;
import juloo.keyboard2.dict.DictionariesActivity;
import juloo.keyboard2.dict.DictionarySwitcher;
import juloo.keyboard2.prefs.LayoutsPreference;
import juloo.keyboard2.sentence.CzechModelPack;
import juloo.keyboard2.sentence.SentenceCorrectionController;
import juloo.keyboard2.suggestions.CandidatesView;
import juloo.keyboard2.suggestions.Suggestions;

public class Keyboard2 extends InputMethodService
  implements SharedPreferences.OnSharedPreferenceChangeListener
{
  /** The view containing the keyboard and candidates view. */
  private ViewGroup _keyboard_container_view;
  private Keyboard2View _keyboard_layout_view;
  private CandidatesView _candidates_view;
  private Suggestions _suggestions;
  private KeyEventHandler _keyeventhandler;
  private SentenceCorrectionController _sentence_correction;
  private KeyboardDictation _dictation;
  private boolean _input_view_active;
  private boolean _show_sentence_area;
  private String _sentence_language;
  private String _editor_package;
  private SharedPreferences _app_language_preferences;
  private AppLanguageHistory _app_languages;
  private NavigableMap<String, String> _suggestion_languages;
  /** If not 'null', the layout to use instead of [_config.current_layout]. */
  private KeyboardData _currentSpecialLayout;
  private boolean _symbols_page;
  /** Layout associated with the currently selected locale. Not 'null'. */
  private KeyboardData _localeTextLayout;
  /** Installed and current locales. */
  private Dictionaries _dictionaries;
  private ViewGroup _emojiPane = null;
  private ViewGroup _clipboard_pane = null;
  private Handler _handler;

  private Config _config;

  private FoldStateTracker _foldStateTracker;

  /** Layout currently visible before it has been modified. */
  KeyboardData current_layout_unmodified()
  {
    if (_currentSpecialLayout != null)
      return _currentSpecialLayout;
    KeyboardData layout = null;
    int layout_i = _config.get_current_layout();
    if (layout_i >= _config.layouts.size())
      layout_i = 0;
    if (layout_i < _config.layouts.size())
      layout = _config.layouts.get(layout_i);
    if (layout == null)
      layout = _localeTextLayout;
    return layout;
  }

  /** Layout currently visible. */
  KeyboardData current_layout()
  {
    if (_currentSpecialLayout != null && !_symbols_page)
      return _currentSpecialLayout;
    return LayoutModifier.modify_layout(current_layout_unmodified());
  }

  void setTextLayout(int l)
  {
    _config.set_current_layout(l);
    _currentSpecialLayout = null;
    _symbols_page = false;
    // The active dictionary depends on the current layout.
    refresh_current_dictionary();
    refresh_candidates_view();
    show_current_layout();
  }

  void incrTextLayout(int delta)
  {
    int s = _config.layouts.size();
    setTextLayout((_config.get_current_layout() + delta + s) % s);
  }

  void setSpecialLayout(KeyboardData l)
  {
    _currentSpecialLayout = l;
    _symbols_page = false;
    show_current_layout();
  }

  private void show_current_layout()
  {
    _keyboard_layout_view.setKeyboard(current_layout());
    _keyeventhandler.refresh_previous_accent_context();
  }

  KeyboardData loadLayout(int layout_id)
  {
    return KeyboardData.load(getResources(), layout_id);
  }

  /** Load a layout that contains a numpad. */
  KeyboardData loadNumpad(int layout_id)
  {
    return LayoutModifier.modify_numpad(KeyboardData.load(getResources(), layout_id),
        current_layout_unmodified());
  }

  KeyboardData loadNumericLayout()
  {
    return loadNumpad(_config.orientation_landscape ?
        R.xml.numeric_landscape : R.xml.numeric);
  }

  KeyboardData loadPinentry(int layout_id)
  {
    return LayoutModifier.modify_pinentry(KeyboardData.load(getResources(), layout_id),
        current_layout_unmodified());
  }

  @Override
  public void onCreate()
  {
    super.onCreate();
    SharedPreferences prefs = DirectBootAwarePreferences.get_shared_preferences(this);
    _handler = new Handler(getMainLooper());
    _foldStateTracker = new FoldStateTracker(this);
    _dictionaries = Dictionaries.instance(this);
    Config.initGlobalConfig(prefs, getResources(),
        _foldStateTracker.isUnfolded(), _dictionaries);
    _config = Config.globalConfig();
    Receiver recvr = this.new Receiver();
    _suggestions = new Suggestions(recvr, _config);
    _keyeventhandler = new KeyEventHandler(this, _config, recvr, _suggestions);
    _dictation = new KeyboardDictation(this, _keyeventhandler::dictation_text_changed);
    _sentence_correction = new SentenceCorrectionController(_handler,
        new SentenceCorrectionController.Host()
        {
          public SentenceTarget sentenceTarget()
          {
            return _keyeventhandler.sentence_target(_sentence_language);
          }

          public void showSentences(SentenceTarget source, List<String> replacements)
          {
            _candidates_view.setSentenceProposals(replacements,
                replacement -> {
                  if (_sentence_correction.canApply(source, replacement))
                    _keyeventhandler.apply_sentence(source, replacement, _sentence_language);
                });
          }

          public void sentencePackUnavailable()
          {
            refresh_candidates_view();
          }
        });
    KeyValue.Stateful._handler = recvr;
    _config.handler = _keyeventhandler;
    prefs.registerOnSharedPreferenceChangeListener(this);
    Logs.set_debug_logs(getResources().getBoolean(R.bool.debug_logs));
    refreshSubtypeImm(null);
    create_keyboard_view();
    ClipboardHistoryService.on_startup(this, _keyeventhandler);
    _foldStateTracker.setChangedCallback(() -> {
      _sentence_correction.invalidate();
      refresh_config();
      show_current_layout();
    });
  }

  @Override
  public void onStartInput(EditorInfo info, boolean restarting)
  {
    super.onStartInput(info, restarting);
    if (_dictation != null)
      _dictation.inputStarted(info, restarting);
  }

  @Override
  public void onFinishInput()
  {
    _dictation.cancel();
    _input_view_active = false;
    _editor_package = null;
    if (_sentence_correction != null)
      _sentence_correction.setActive(false);
    if (_keyeventhandler != null)
      _keyeventhandler.finished();
    super.onFinishInput();
  }

  @Override
  public void onDestroy() {
    _dictation.cancel();
    Config.globalPrefs().unregisterOnSharedPreferenceChangeListener(this);
    _sentence_correction.close();
    _suggestions.close();
    super.onDestroy();

    _foldStateTracker.close();
  }

  private void create_keyboard_view()
  {
    _keyboard_container_view = (ViewGroup)inflate_view(R.layout.keyboard);
    _keyboard_layout_view = (Keyboard2View)_keyboard_container_view.findViewById(R.id.keyboard_view);
    _keyboard_layout_view.setSuggestionLanguage(_sentence_language);
    _candidates_view = (CandidatesView)_keyboard_container_view.findViewById(R.id.candidates_view);
    _candidates_view.setSentenceWidthChangeListener(_sentence_correction::invalidate);
    _dictation.attach(_keyboard_container_view.findViewById(R.id.dictation_controls));
  }

  InputMethodManager get_imm()
  {
    return (InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
  }

  private void refreshSubtypeImm(InputMethodSubtype selected)
  {
    _config.shouldOfferVoiceTyping = true;
    KeyboardData default_layout = null;
    _config.device_locales = DeviceLocales.load(this, selected);
    if (_config.device_locales.default_ != null)
    {
      String layout_name = _config.device_locales.default_.default_layout;
      if (layout_name != null)
        default_layout = LayoutsPreference.layout_of_string(getResources(), layout_name);
    }
    _config.extra_keys_subtype = _config.device_locales.extra_keys();
    if (default_layout == null)
      default_layout = loadLayout(R.xml.latn_qwerty_us);
    _localeTextLayout = default_layout;
  }

  private void refresh_current_dictionary()
  {
    _config.should_show_dictionary_switch =
      (_config.device_locales.installed.size() > 0);
    String selected = _dictionaries.get_selected(_config);
    DeviceLocales.Loc subtype = _config.device_locales.default_;
    String subtypeTag = subtype == null ? null : subtype.lang_tag;
    String deviceLanguage = Locale.getDefault().getLanguage();

    String subtypeDictionary = subtype == null ? null : subtype.dictionary;
    Set<String> installed = _dictionaries.get_installed();
    List<String> languages = CzechModelPack.installedLanguages(this);
    for (DeviceLocales.Loc enabled : _config.device_locales.installed)
      languages.add(enabled.lang_tag);
    languages.add(SentenceLanguage.resolve(null, subtypeTag, deviceLanguage));
    _suggestion_languages = SuggestionLanguageCycle.choices(installed, languages,
        installed.contains(selected) ? selected : subtypeDictionary);
    _config.should_offer_language_switch = _suggestion_languages.size() > 1;

    String remembered = _app_languages == null ? null : _app_languages.get(_editor_package);
    String rememberedLanguage = SentenceLanguage.primaryLanguage(remembered);
    if (rememberedLanguage != null && _suggestion_languages.containsKey(rememberedLanguage))
      selected = installed.contains(remembered) ? remembered : _suggestion_languages.get(rememberedLanguage);
    _sentence_language = SentenceLanguage.resolve(selected, subtypeTag, deviceLanguage);
    _keyboard_layout_view.setSuggestionLanguage(_sentence_language);

    String dictionary = selected == null ? subtypeDictionary : selected;
    if (!installed.contains(dictionary))
      dictionary = _sentence_language == null ? null : _suggestion_languages.get(_sentence_language);
    _dictionaries.set_current_dictionary(_config, installed.contains(dictionary) ? dictionary : null);
  }

  private void loadAppLanguages()
  {
    if (_app_languages != null)
      return;
    if (VERSION.SDK_INT >= 24)
    {
      UserManager manager = getSystemService(UserManager.class);
      if (manager == null || !manager.isUserUnlocked() || isDeviceProtectedStorage())
        return;
    }
    _app_language_preferences = getSharedPreferences("app_languages", MODE_PRIVATE);
    _app_languages = new AppLanguageHistory(_app_language_preferences.getString("recent", ""));
  }

  private void rememberAppLanguage(String choice)
  {
    _app_languages.remember(_editor_package, choice);
    _app_language_preferences.edit().putString("recent", _app_languages.serialize()).apply();
  }

  /** Remember and apply the dictionary chosen by the user for the current
      context. */
  private void select_dictionary(String dict_name)
  {
    if (_app_languages != null && _editor_package != null)
      rememberAppLanguage(dict_name);
    else
      _dictionaries.set_selected(_config, dict_name);
    refresh_current_dictionary();
    refresh_candidates_view();
  }

  private void cycle_suggestion_language(boolean forward)
  {
    String next = SuggestionLanguageCycle.next(_suggestion_languages, _sentence_language, forward);
    if (next == null)
      return;
    select_dictionary(next);
    Toast.makeText(this, Locale.forLanguageTag(_sentence_language).getDisplayLanguage(),
        Toast.LENGTH_SHORT).show();
  }

  private void refresh_candidates_view()
  {
    _sentence_correction.setPack(_config.sentence_correction_enabled
        ? CzechModelPack.installed(this, _sentence_language) : null);
    _show_sentence_area = _config.suggestions_enabled
      && _config.editor_config.allow_sentence_correction
      && _sentence_correction.isAvailable();
    _candidates_view.setSentenceAreaEnabled(_show_sentence_area, _config.sentence_suggestion_count);
    _sentence_correction.setMaxProposals(_config.sentence_suggestion_count);
    _sentence_correction.setActive(_input_view_active && _show_sentence_area);
    boolean should_show = _config.suggestions_enabled
      && _config.editor_config.should_show_candidates_view
      && (!_config.split_layout || _show_sentence_area);
    if (should_show)
    {
      _candidates_view.refresh_config(_config);
      _keyeventhandler.dictionary_changed();
    }
    _candidates_view.setVisibility(should_show ? View.VISIBLE : View.GONE);
  }

  /** Might re-create the keyboard view. [_keyboard_layout_view.setKeyboard()] and
      [setInputView()] must be called soon after. */
  private void refresh_config()
  {
    int prev_theme = _config.theme;
    _config.refresh(getResources(), _foldStateTracker.isUnfolded(), _dictionaries);
    refresh_current_dictionary();
    // Refreshing the theme config requires re-creating the views
    if (KeyboardDictation.enabled())
      _config.shouldOfferVoiceTyping = true;
    if (prev_theme != _config.theme)
    {
      create_keyboard_view();
      _emojiPane = null;
      _clipboard_pane = null;
      setInputView(_keyboard_container_view);
    }
    // Set keyboard background opacity
    Drawable bg = _keyboard_container_view.getBackground().mutate();
    bg.setAlpha(_config.keyboardOpacity);
    _keyboard_container_view.setBackground(bg);
    _keyboard_layout_view.reset();
    refresh_candidates_view();
  }

  private KeyboardData refresh_special_layout()
  {
    if (_config.editor_config.numeric_layout)
    {
      switch (_config.selected_number_layout)
      {
        case PIN:
          return loadPinentry(_config.orientation_landscape ?
              R.xml.pin_landscape : R.xml.pin);
        case NUMBER:
          return loadNumericLayout();
      }
    }
    return null;
  }

  @Override
  public void onStartInputView(EditorInfo info, boolean restarting)
  {
    _sentence_correction.setActive(false);
    _input_view_active = true;
    _editor_package = info.packageName;
    loadAppLanguages();
    _config.editor_config.refresh(info, getResources());
    refresh_config();
    if (_app_languages != null && _editor_package != null)
    {
      String choice = _config.current_dictionary_name;
      rememberAppLanguage(choice == null ? _sentence_language : choice);
    }
    if (!restarting || !_symbols_page || _config.editor_config.numeric_layout)
    {
      _symbols_page = false;
      _currentSpecialLayout = refresh_special_layout();
    }
    _keyboard_layout_view.setKeyboard(current_layout());
    _keyeventhandler.started();
    setInputView(_keyboard_container_view);
    Logs.debug_startup_input_view(info, _config);
  }

  @Override
  public void setExtractViewShown(boolean shown){
      super.setExtractViewShown(false);
  }

  @Override
  public void setInputView(View v)
  {
    if (v != _keyboard_container_view && _dictation != null)
      _dictation.cancel();
    ViewParent parent = v.getParent();
    if (parent != null && parent instanceof ViewGroup)
      ((ViewGroup)parent).removeView(v);
    super.setInputView(v);
    updateSoftInputWindowLayoutParams();
    v.requestApplyInsets();
  }

  @Override
  public void onComputeInsets(Insets insets)
  {
    super.onComputeInsets(insets);
    if (_keyboard_container_view == null)
      return;
    View bar = _keyboard_container_view.findViewById(R.id.dictation_controls);
    if (!bar.isShown())
      bar = _candidates_view;
    if (!bar.isAttachedToWindow() || !bar.isShown() || bar.getHeight() == 0)
      return;
    // Include all controls above the keys in the IME's touchable window.
    int[] position = new int[2];
    bar.getLocationInWindow(position);
    int top = position[1];
    insets.contentTopInsets = Math.min(insets.contentTopInsets, top);
    insets.visibleTopInsets = Math.min(insets.visibleTopInsets, top);
    if (insets.touchableInsets == Insets.TOUCHABLE_INSETS_REGION)
      insets.touchableRegion.union(new android.graphics.Rect(position[0], top,
          position[0] + bar.getWidth(), top + bar.getHeight() +
          (bar != _candidates_view && _candidates_view.isShown() ? _candidates_view.getHeight() : 0)));
  }

  @Override
  public void updateFullscreenMode() {
    super.updateFullscreenMode();
    updateSoftInputWindowLayoutParams();
  }

  private void updateSoftInputWindowLayoutParams() {
    final Window window = getWindow().getWindow();
    // On API >= 35, Keyboard2View behaves as edge-to-edge
    // APIs 30 to 34 have visual artifact when edge-to-edge is enabled
    if (VERSION.SDK_INT >= 35)
    {
      WindowManager.LayoutParams wattrs = window.getAttributes();
      wattrs.layoutInDisplayCutoutMode =
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
      // Allow to draw behind system bars
      wattrs.setFitInsetsTypes(0);
      window.setDecorFitsSystemWindows(false);
    }
    updateLayoutHeightOf(window, ViewGroup.LayoutParams.MATCH_PARENT);
    final View inputArea = window.findViewById(android.R.id.inputArea);

    updateLayoutHeightOf(
            (View) inputArea.getParent(),
            isFullscreenMode()
                    ? ViewGroup.LayoutParams.MATCH_PARENT
                    : ViewGroup.LayoutParams.WRAP_CONTENT);
    updateLayoutGravityOf((View) inputArea.getParent(), Gravity.BOTTOM);

  }

  private static void updateLayoutHeightOf(final Window window, final int layoutHeight) {
    final WindowManager.LayoutParams params = window.getAttributes();
    if (params != null && params.height != layoutHeight) {
      params.height = layoutHeight;
      window.setAttributes(params);
    }
  }

  private static void updateLayoutHeightOf(final View view, final int layoutHeight) {
    final ViewGroup.LayoutParams params = view.getLayoutParams();
    if (params != null && params.height != layoutHeight) {
      params.height = layoutHeight;
      view.setLayoutParams(params);
    }
  }

  private static void updateLayoutGravityOf(final View view, final int layoutGravity) {
    final ViewGroup.LayoutParams lp = view.getLayoutParams();
    if (lp instanceof LinearLayout.LayoutParams) {
      final LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) lp;
      if (params.gravity != layoutGravity) {
        params.gravity = layoutGravity;
        view.setLayoutParams(params);
      }
    } else if (lp instanceof FrameLayout.LayoutParams) {
      final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) lp;
      if (params.gravity != layoutGravity) {
        params.gravity = layoutGravity;
        view.setLayoutParams(params);
      }
    }
  }

  @Override
  public void onCurrentInputMethodSubtypeChanged(InputMethodSubtype subtype)
  {
    refreshSubtypeImm(subtype);
    refresh_current_dictionary();
    refresh_candidates_view();
    show_current_layout();
  }

  @Override
  public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd)
  {
    super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
    if (oldSelStart != newSelStart || oldSelEnd != newSelEnd)
      _dictation.selectionChanged(newSelStart, newSelEnd);
    _keyeventhandler.selection_updated(oldSelStart, newSelStart, newSelEnd,
        candidatesStart, candidatesEnd);
    if (oldSelStart != newSelStart || oldSelEnd != newSelEnd)
      _sentence_correction.editorChanged();
    if ((oldSelStart == oldSelEnd) != (newSelStart == newSelEnd))
      _keyboard_layout_view.set_selection_state(newSelStart != newSelEnd);
  }

  @Override
  public void onFinishInputView(boolean finishingInput)
  {
    _dictation.cancel();
    _input_view_active = false;
    _sentence_correction.setActive(false);
    super.onFinishInputView(finishingInput);
    _keyboard_layout_view.reset();
  }

  @Override
  public void onConfigurationChanged(Configuration config)
  {
    if (_sentence_correction != null)
      _sentence_correction.invalidate();
    super.onConfigurationChanged(config);
  }

  @Override
  public void onSharedPreferenceChanged(SharedPreferences _prefs, String _key)
  {
    if (!KeyboardDictation.enabled())
      _dictation.cancel();
    refresh_config();
    show_current_layout();
  }

  @Override
  public boolean onEvaluateFullscreenMode()
  {
    /* Entirely disable fullscreen mode. */
    return false;
  }

  @Override
  public boolean onEvaluateInputViewShown()
  {
    // Since Android 16, this method returns [false] for unknown reasons.
    if (super.onEvaluateInputViewShown())
      return true;
    if (getResources().getConfiguration().hardKeyboardHidden
        == Configuration.HARDKEYBOARDHIDDEN_NO
        && _config.physical_keyboard_hide)
    {
      Logs.debug("Physical keyboard is present");
      return false;
    }
    return true;
  }

  public void launch_dictionaries_activity()
  {
    start_activity(DictionariesActivity.class);
  }

  /** Called from [onClick] attributes. */
  public void launch_dictionaries_activity(View v)
  {
    launch_dictionaries_activity();
  }

  void start_activity(Class cls)
  {
    Intent intent = new Intent(this, cls);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(intent);
  }

  /** Not static */
  public class Receiver implements KeyEventHandler.IReceiver,
         KeyValue.Stateful.Symbol_provider, DictionarySwitcher.Callback
  {
    public void handle_event_key(KeyValue.Event ev)
    {
      switch (ev)
      {
        case CONFIG:
          start_activity(SettingsActivity.class);
          break;

        case SWITCH_TEXT:
          setSpecialLayout(null);
          break;

        case SWITCH_SYMBOLS:
          _currentSpecialLayout = loadLayout(R.xml.simplified_symbols);
          _symbols_page = true;
          show_current_layout();
          break;

        case SWITCH_NUMERIC:
          setSpecialLayout(loadNumericLayout());
          break;

        case SWITCH_EMOJI:
          if (_emojiPane == null)
            _emojiPane = (ViewGroup)inflate_view(R.layout.emoji_pane);
          setInputView(_emojiPane);
          break;

        case SWITCH_CLIPBOARD:
          if (_clipboard_pane == null)
            _clipboard_pane = (ViewGroup)inflate_view(R.layout.clipboard_pane);
          setInputView(_clipboard_pane);
          break;

        case SWITCH_BACK_EMOJI:
        case SWITCH_BACK_CLIPBOARD:
          setInputView(_keyboard_container_view);
          break;

        case CHANGE_METHOD_PICKER:
          get_imm().showInputMethodPicker();
          break;

        case CHANGE_METHOD_PREV:
          if (VERSION.SDK_INT < 28)
            get_imm().switchToLastInputMethod(getConnectionToken());
          else
            switchToPreviousInputMethod();
          break;

        case CHANGE_METHOD_NEXT:
          if (VERSION.SDK_INT < 28)
            get_imm().switchToNextInputMethod(getConnectionToken(), false);
          else
            switchToNextInputMethod(false);
          break;

        case ACTION:
          InputConnection conn = getCurrentInputConnection();
          if (conn != null)
            conn.performEditorAction(_config.editor_config.actionId);
          break;

        case SWITCH_FORWARD:
          incrTextLayout(1);
          break;

        case SWITCH_BACKWARD:
          incrTextLayout(-1);
          break;

        case SWITCH_LANGUAGE_FORWARD:
        case SWITCH_LANGUAGE_BACKWARD:
          cycle_suggestion_language(ev == KeyValue.Event.SWITCH_LANGUAGE_FORWARD);
          break;

        case SWITCH_GREEKMATH:
          setSpecialLayout(loadNumpad(R.xml.greekmath));
          break;

        case CAPS_LOCK:
          set_shift_state(true, true);
          break;

        case SWITCH_VOICE_TYPING:
          if (KeyboardDictation.enabled())
            _dictation.toggle();
          else if (!VoiceImeSwitcher.switch_to_voice_ime(Keyboard2.this, get_imm(),
                Config.globalPrefs()))
            _config.shouldOfferVoiceTyping = false;
          break;

        case SWITCH_VOICE_TYPING_CHOOSER:
          VoiceImeSwitcher.choose_voice_ime(Keyboard2.this, get_imm(),
              Config.globalPrefs());
          break;

        case HIDE_SELF:
          Keyboard2.this.requestHideSelf(0);
          break;

        case CHANGE_DICTIONARY:
          new DictionarySwitcher(Keyboard2.this, _dictionaries, this).choose();
          break;
      }
    }

    public void set_shift_state(boolean state, boolean lock)
    {
      _keyboard_layout_view.set_shift_state(state, lock);
    }

    public void set_compose_pending(boolean pending)
    {
      _keyboard_layout_view.set_compose_pending(pending);
    }

    public void selection_state_changed(boolean selection_is_ongoing)
    {
      _keyboard_layout_view.set_selection_state(selection_is_ongoing);
    }

    public boolean shows_previous_accent_key()
    {
      return _keyboard_layout_view.hasCzechCaronKey();
    }

    public void set_previous_accent_ring(boolean ring)
    {
      _keyboard_layout_view.setCzechRingContext(ring);
    }

    public InputConnection getCurrentInputConnection()
    {
      return Keyboard2.this.getCurrentInputConnection();
    }

    public Handler getHandler()
    {
      return _handler;
    }

    public void before_manual_edit()
    {
      _dictation.beforeEdit();
    }

    public void sentence_context_changed()
    {
      _sentence_correction.editorChanged();
    }

    public void set_suggestions(Suggestions suggestions)
    {
      _candidates_view.set_candidates(suggestions);
      if (_config.split_layout)
        _keyboard_layout_view.invalidate();
    }

    public String provide_stateful_key_symbol(KeyValue.Stateful q)
    {
      if (_show_sentence_area && _config.split_layout)
        return null;
      switch (q)
      {
        case Complete_first: return _suggestions.suggestions[0];
        case Complete_second: return _suggestions.suggestions[1];
        case Complete_third: return _suggestions.suggestions[2];
        case Complete_emoji: return _suggestions.emoji_suggestion;
      }
      return "";
    }

    public void on_change_dictionary(String dict_name)
    {
      select_dictionary(dict_name);
    }

    public void launch_dictionaries_activity()
    {
      Keyboard2.this.launch_dictionaries_activity();
    }
  }

  private IBinder getConnectionToken()
  {
    return getWindow().getWindow().getAttributes().token;
  }

  private View inflate_view(int layout)
  {
    return View.inflate(new ContextThemeWrapper(this, _config.theme), layout, null);
  }
}
