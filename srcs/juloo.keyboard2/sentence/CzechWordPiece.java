package juloo.keyboard2.sentence;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Case-sensitive BERT WordPiece used after UDPipe 1 tokenization by the UFAL checkpoint. */
final class CzechWordPiece implements BartSentenceTokenizer
{
  static final int PAD = 0, BEGIN = 1, END = 2, UNKNOWN = 3;
  static final int VOCABULARY = 32000;
  private static final String CONTINUATION = "##";
  private final List<String> _tokens;
  private final Map<String, Integer> _ids = new HashMap<>();

  CzechWordPiece(File vocab) throws IOException
  {
    this(readVocabulary(vocab));
  }

  CzechWordPiece(List<String> vocabulary)
  {
    _tokens = vocabulary;
    for (int i = 0; i < vocabulary.size(); i++)
      _ids.put(vocabulary.get(i), i);
  }

  private static List<String> readVocabulary(File vocab) throws IOException
  {
    if (vocab.length() > 2 * 1024 * 1024)
      throw new IOException("Invalid Czech WordPiece vocabulary");
    List<String> entries = new ArrayList<>();
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(
        new FileInputStream(vocab), StandardCharsets.UTF_8)))
    {
      String line;
      while ((line = reader.readLine()) != null)
        entries.add(line);
    }
    if (entries.size() != VOCABULARY || !entries.get(PAD).equals("[PAD]")
        || !entries.get(BEGIN).equals("[CLS]") || !entries.get(END).equals("[SEP]")
        || !entries.get(UNKNOWN).equals("[UNK]") || !entries.get(4).equals("[MASK]"))
      throw new IOException("Unexpected Czech WordPiece vocabulary");
    return entries;
  }

  @Override
  public long[] encode(String text)
  {
    List<Integer> ids = new ArrayList<>();
    ids.add(BEGIN);
    StringBuilder word = new StringBuilder();
    for (int i = 0; i < text.length();)
    {
      int cp = text.codePointAt(i);
      i += Character.charCount(cp);
      if (Character.isWhitespace(cp) || Character.isSpaceChar(cp))
        appendWord(ids, word);
      else if (isPunctuation(cp))
      {
        appendWord(ids, word);
        word.appendCodePoint(cp);
        appendWord(ids, word);
      }
      else if (cp != 0xfffd && !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
        word.appendCodePoint(cp);
      if (ids.size() >= CONTEXT)
        return null;
    }
    appendWord(ids, word);
    ids.add(END);
    if (ids.size() > CONTEXT)
      return null;
    long[] input = new long[ids.size()];
    for (int i = 0; i < ids.size(); i++)
      input[i] = ids.get(i);
    return input;
  }

  private void appendWord(List<Integer> ids, StringBuilder word)
  {
    if (word.length() == 0)
      return;
    if (word.codePointCount(0, word.length()) > 100)
      ids.add(UNKNOWN);
    else
    {
      List<Integer> pieces = new ArrayList<>();
      int start = 0;
      while (start < word.length())
      {
        int end = word.length();
        Integer id = null;
        while (end > start)
        {
          String fragment = word.substring(start, end);
          id = _ids.get(start == 0 ? fragment : CONTINUATION + fragment);
          if (id != null)
            break;
          end -= Character.charCount(Character.codePointBefore(word, end));
        }
        if (id == null)
        {
          pieces.clear();
          pieces.add(UNKNOWN);
          break;
        }
        pieces.add(id);
        start = end;
      }
      ids.addAll(pieces);
    }
    word.setLength(0);
  }

  @Override
  public String decode(long[] ids)
  {
    StringBuilder words = new StringBuilder();
    for (long id : ids)
    {
      if (id == END)
        break;
      if (id == UNKNOWN || id >= _tokens.size() || id < 0)
        return null;
      if (id <= 4)
        continue;
      String piece = _tokens.get((int)id);
      if (piece.startsWith(CONTINUATION))
        words.append(piece.substring(CONTINUATION.length()));
      else
      {
        if (words.length() != 0)
          words.append(' ');
        words.append(piece);
      }
    }
    return words.length() == 0 ? null : words.toString();
  }

  /** BertPreTokenizer splits ASCII punctuation and the Unicode punctuation categories. */
  static boolean isPunctuation(int cp)
  {
    if ((cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64)
        || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126))
      return true;
    switch (Character.getType(cp))
    {
      case Character.CONNECTOR_PUNCTUATION:
      case Character.DASH_PUNCTUATION:
      case Character.START_PUNCTUATION:
      case Character.END_PUNCTUATION:
      case Character.INITIAL_QUOTE_PUNCTUATION:
      case Character.FINAL_QUOTE_PUNCTUATION:
      case Character.OTHER_PUNCTUATION: return true;
      default: return false;
    }
  }
}
