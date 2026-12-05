package juloo.keyboard2;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xmlpull.v1.XmlPullParser;
import static org.junit.Assert.*;

public class SimplifiedLayoutTest
{
  private static final String LETTERS = "srcs/layouts/latn_qwerty_cs_en.xml";
  private static final String SYMBOLS = "res/xml/simplified_symbols.xml";
  private static final String[] SIMPLE_LETTER_LAYOUTS = {
    LETTERS, "srcs/layouts/latn_qwerty_cs_en_simple.xml",
    "srcs/layouts/latn_qwertz_en_simple.xml", "srcs/layouts/latn_qwerty_en_simple.xml"
  };

  @Test
  public void bundledLayersHaveDedicatedTargetsAndMatchingSwitchPositions() throws Exception
  {
    KeyboardData letters = parse(read(LETTERS));
    KeyboardData symbols = parse(read(SYMBOLS));
    assertEquals("Czech / English (Simple)", letters.name);
    assertFalse(letters.extra_keys);

    KeyboardData.Row home = letters.rows.get(1);
    assertEquals('l', home.keys.get(8).getKeyValue(0).getChar());
    assertEquals(KeyValue.Editing.ACCENT_PREVIOUS_ACUTE,
        home.keys.get(9).getKeyValue(0).getEditing());
    assertEquals(KeyValue.Editing.SELECT_ALL, home.keys.get(0).verticalSwipe.getEditing());
    assertEquals(KeyValue.Editing.SELECT_WORD, home.keys.get(0).upwardSwipe.getEditing());

    KeyboardData.Row third = letters.rows.get(2);
    assertEquals('c', third.keys.get(3).getKeyValue(0).getChar());
    assertEquals(KeyValue.Editing.COPY, third.keys.get(3).verticalSwipe.getEditing());
    assertEquals('v', third.keys.get(4).getKeyValue(0).getChar());
    assertEquals(KeyValue.Editing.PASTE, third.keys.get(4).verticalSwipe.getEditing());
    assertEquals(KeyValue.Event.SWITCH_CLIPBOARD, third.keys.get(4).upwardSwipe.getEvent());
    assertEquals('m', third.keys.get(7).getKeyValue(0).getChar());
    assertEquals(KeyValue.Editing.ACCENT_PREVIOUS_CARON,
        third.keys.get(8).getKeyValue(0).getEditing());

    KeyboardData.Row letterBottom = letters.rows.get(3);
    KeyboardData.Row symbolBottom = symbols.rows.get(3);
    assertEquals("123", letterBottom.keys.get(0).getKeyValue(0).getString());
    assertEquals("ABC", symbolBottom.keys.get(0).getKeyValue(0).getString());
    assertEquals(KeyValue.Event.SWITCH_FORWARD, symbolBottom.keys.get(0).getKeyValue(7).getEvent());
    assertEquals(',', letterBottom.keys.get(1).getKeyValue(0).getChar());
    for (KeyboardData.Row row : new KeyboardData.Row[] {letterBottom, symbolBottom})
    {
      KeyboardData.Key space = row.keys.get(2);
      assertEquals(KeyValue.Editing.SPACE_TRACKPAD, space.getKeyValue(0).getEditing());
      assertEquals(KeyValue.Event.SWITCH_LANGUAGE_FORWARD, space.getKeyValue(7).getEvent());
      assertEquals(KeyValue.Event.SWITCH_LANGUAGE_BACKWARD, space.getKeyValue(8).getEvent());
      assertEquals(KeyValue.Slider.Cursor_left, space.getKeyValue(5).getSlider());
      assertEquals(KeyValue.Slider.Cursor_right, space.getKeyValue(6).getSlider());
    }
    assertEquals('.', letterBottom.keys.get(3).getKeyValue(0).getChar());
    for (int i = 0; i < letterBottom.keys.size(); i++)
      assertEquals(letterBottom.keys.get(i).width, symbolBottom.keys.get(i).width, 0f);

    assertEquals("12(3)", new String(new char[] {tap(symbols, 0, 0), tap(symbols, 0, 1),
        tap(symbols, 1, 6), tap(symbols, 0, 2), tap(symbols, 1, 7)}));
    assertEquals('@', tap(symbols, 1, 0));
    assertEquals('[', tap(symbols, 1, 8));
    assertEquals(']', tap(symbols, 1, 9));
    assertEquals('{', tap(symbols, 2, 0));
    assertEquals('}', tap(symbols, 2, 1));
  }

  @Test
  public void lettersUseQwertzWithPairedBracketAndBraceShortcuts() throws Exception
  {
    KeyboardData letters = parse(read(LETTERS));
    StringBuilder topRow = new StringBuilder();
    for (KeyboardData.Key key : letters.rows.get(0).keys)
      topRow.append(key.getKeyValue(0).getChar());
    assertEquals("qwertzuiop", topRow.toString());
    assertEquals('y', tap(letters, 2, 1));
    assertEquals('[', letters.rows.get(1).keys.get(3).verticalSwipe.getChar());
    assertEquals(']', letters.rows.get(1).keys.get(4).verticalSwipe.getChar());
    assertEquals('{', letters.rows.get(2).keys.get(5).verticalSwipe.getChar());
    assertEquals('}', letters.rows.get(2).keys.get(6).verticalSwipe.getChar());
  }

  @Test
  public void bundledVariantsKeepTheirLetterOrderAccentPolicyAndEditingGestures() throws Exception
  {
    for (int i = 0; i < SIMPLE_LETTER_LAYOUTS.length; i++)
    {
      KeyboardData layout = parse(read(SIMPLE_LETTER_LAYOUTS[i]));
      boolean withAccents = i < 2;
      boolean qwerty = i % 2 == 1;
      assertEquals(10f, layout.keysWidth, 0.0001f);
      assertEquals(qwerty ? 'y' : 'z', tap(layout, 0, 5));
      assertEquals(qwerty ? 'z' : 'y', tap(layout, 2, 1));
      assertEquals(withAccents,
          layout.getKeys().containsKey(KeyValue.getKeyByName("accent_previous_acute")));
      assertEquals(withAccents,
          layout.getKeys().containsKey(KeyValue.getKeyByName("accent_previous_caron")));

      List<KeyboardData.Key> home = layout.rows.get(1).keys;
      List<KeyboardData.Key> third = layout.rows.get(2).keys;
      KeyboardData.Key backspace = third.get(third.size() - 1);
      assertEquals(withAccents ? 0f : 0.5f, home.get(0).shift, 0f);
      assertEquals(withAccents ? 1f : 1.5f, third.get(0).width, 0f);
      assertEquals(withAccents ? 1f : 1.5f, backspace.width, 0f);
      assertEquals(KeyValue.Editing.DELETE_WORD, backspace.getKeyValue(5).getEditing());
      assertEquals(KeyValue.Editing.PASTE, third.get(4).verticalSwipe.getEditing());
      assertEquals(KeyValue.Event.SWITCH_CLIPBOARD, third.get(4).upwardSwipe.getEvent());

      List<KeyboardData.Key> bottom = layout.rows.get(3).keys;
      assertEquals(KeyValue.Event.SWITCH_FORWARD, bottom.get(0).getKeyValue(7).getEvent());
      assertEquals(KeyValue.Editing.SPACE_TRACKPAD, bottom.get(2).getKeyValue(0).getEditing());
      assertEquals(KeyValue.Event.SWITCH_LANGUAGE_FORWARD, bottom.get(2).getKeyValue(7).getEvent());
    }
  }

  @Test
  public void alphabeticLayoutAllowsAnOptionalNumberRow() throws Exception
  {
    KeyboardData letters = parse(read(LETTERS));
    KeyboardData symbols = parse(read(SYMBOLS));
    assertFalse(letters.embedded_number_row);
    assertTrue(symbols.embedded_number_row);

    StringBuilder digits = new StringBuilder();
    for (KeyboardData.Key key : symbols.rows.get(0).keys)
      digits.append(key.getKeyValue(0).getChar());
    assertEquals("1234567890", digits.toString());
  }

  @Test
  public void numberRowSymbolsDoNotDuplicateLetterShortcuts() throws Exception
  {
    String numberRowXml = read("res/xml/number_row.xml");
    String row = numberRowXml.substring(numberRowXml.indexOf("<row"));
    KeyboardData numberRow = parse("<keyboard>" + row + "</keyboard>");
    StringBuilder numberRowSymbols = new StringBuilder();
    for (KeyboardData.Key key : numberRow.rows.get(0).keys)
    {
      KeyValue swipe = key.getKeyValue(4);
      if (swipe == null)
        swipe = key.getKeyValue(3);
      numberRowSymbols.append(swipe.getChar());
    }
    assertEquals("!@#$%^&*()", numberRowSymbols.toString());

    KeyboardData letters = parse(read(LETTERS));
    for (KeyboardData.Row letterRow : letters.rows)
      for (KeyboardData.Key key : letterRow.keys)
        for (KeyValue swipe : new KeyValue[] {key.verticalSwipe, key.upwardSwipe})
          if (swipe != null && swipe.getKind() == KeyValue.Kind.Char)
            assertEquals("Duplicate number-row symbol " + swipe.getChar(), -1,
                numberRowSymbols.indexOf(swipe.getString()));
  }

  @Test
  public void bothLayersProvideWordDeletionAndDictation() throws Exception
  {
    for (String file : new String[] {LETTERS, SYMBOLS})
    {
      KeyboardData layout = parse(read(file));
      KeyboardData.Key backspace = layout.rows.get(2).keys.get(9);
      assertEquals(KeyValue.Editing.BACKSPACE, backspace.getKeyValue(0).getEditing());
      assertEquals(KeyValue.Editing.DELETE_WORD, backspace.getKeyValue(5).getEditing());

      KeyboardData.Key enter = layout.rows.get(3).keys.get(4);
      assertEquals(KeyValue.Event.SWITCH_VOICE_TYPING, enter.getKeyValue(1).getEvent());
      assertFalse(enter.keyHasFlag(1, KeyboardData.Key.F_LOC));
    }
  }

  @Test
  public void customRemapChangesTheSharedActionAndItsSymbol() throws Exception
  {
    String bundled = read(LETTERS);
    assertEquals('~', parse(bundled).rows.get(0).keys.get(1).verticalSwipe.getChar());
    String example = bundled.replace("c=\"w\" swipe=\"~\"", "c=\"w\" swipe=\"°\"");
    KeyboardData remapped = parse(example);
    KeyboardData.Key w = remapped.rows.get(0).keys.get(1);
    assertEquals('w', w.getKeyValue(0).getChar());
    assertEquals('°', w.verticalSwipe.getChar());
    assertEquals("°", w.verticalSwipe.getString());
    assertNull(w.getKeyValue(7));
    assertNull(w.getKeyValue(8));
    assertEquals(w.verticalSwipe, remapped.rows.get(0).updateWidth(20f).keys.get(1).verticalSwipe);
  }

  @Test
  public void olderDirectionalLayoutsKeepTheirIndependentActions() throws Exception
  {
    KeyboardData legacy = parse("<keyboard><row><key c='c' n='copy' s='cut'/></row></keyboard>");
    KeyboardData.Key c = legacy.rows.get(0).keys.get(0);
    assertTrue(legacy.extra_keys);
    assertNull(c.verticalSwipe);
    assertEquals(KeyValue.Editing.COPY, c.getKeyValue(7).getEditing());
    assertEquals(KeyValue.Editing.CUT, c.getKeyValue(8).getEditing());
  }

  private static char tap(KeyboardData layout, int row, int key)
  {
    return layout.rows.get(row).keys.get(key).getKeyValue(0).getChar();
  }

  private static String read(String path) throws Exception
  {
    return new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8);
  }

  /** Adapt the JVM's XML tree to the subset of Android's parser used by KeyboardData. */
  private static KeyboardData parse(String xml) throws Exception
  {
    Element root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new InputSource(new StringReader(xml))).getDocumentElement();
    List<Element> events = new ArrayList<>();
    collectTags(root, events);
    int[] index = {-1};
    XmlPullParser parser = (XmlPullParser) Proxy.newProxyInstance(
        XmlPullParser.class.getClassLoader(), new Class<?>[] {XmlPullParser.class},
        (proxy, method, args) -> {
          switch (method.getName())
          {
            case "next":
              if (++index[0] == events.size())
                return XmlPullParser.END_DOCUMENT;
              return events.get(index[0]) == null ? XmlPullParser.END_TAG : XmlPullParser.START_TAG;
            case "getName": return events.get(index[0]).getTagName();
            case "getAttributeValue":
              Element element = events.get(index[0]);
              String name = (String)args[1];
              return element.hasAttribute(name) ? element.getAttribute(name) : null;
            case "getPositionDescription": return "in test XML";
            default: throw new UnsupportedOperationException(method.getName());
          }
        });
    return KeyboardData.parse_keyboard(parser);
  }

  private static void collectTags(Element element, List<Element> events)
  {
    events.add(element);
    for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling())
      if (child instanceof Element)
        collectTags((Element)child, events);
    events.add(null);
  }
}
