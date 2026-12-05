package juloo.keyboard2.sentence;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;

/** BART's GPT-2 byte-level BPE, including the tokenizer's whitespace boundaries. */
final class EnglishByteBpe implements BartSentenceTokenizer
{
  static final int MAX_VOCABULARY = 65536;
  private static final int MAX_VOCAB_BYTES = 4 * 1024 * 1024;
  private static final int MAX_MERGES_BYTES = 2 * 1024 * 1024;
  private static final int MAX_CHUNK_BYTES = 512;
  private static final int MAX_TEXT_LENGTH = 4096;
  private static final char[] BYTE_SYMBOLS = byteSymbols();
  private static final int[] SYMBOL_BYTES = symbolBytes();
  private static final String SPACE_SET = "\\p{Z}\\t\\n\\u000B\\f\\r\\u0085";
  private static final String SPACE = "[" + SPACE_SET + "]";
  private static final Pattern PIECES = Pattern.compile(
      "'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^" + SPACE_SET + "\\p{L}\\p{N}]+|"
      + SPACE + "+(?![^" + SPACE_SET + "])|" + SPACE + "+");

  final int bos, pad, eos, unknown, mask;
  private final Map<String, Integer> _vocabulary;
  private final String[] _tokens;
  private final Map<String, Integer> _merges;

  EnglishByteBpe(File pack) throws IOException
  {
    this(readVocabulary(new File(pack, "vocab.json")), readMerges(new File(pack, "merges.txt")));

  }

  EnglishByteBpe(Map<String, Integer> vocabulary, Map<String, Integer> merges) throws IOException
  {
    _vocabulary = vocabulary;
    _merges = merges;
    _tokens = new String[vocabulary.size()];
    for (Map.Entry<String, Integer> entry : vocabulary.entrySet())
    {
      int id = entry.getValue();
      if (id < 0 || id >= _tokens.length || _tokens[id] != null || entry.getKey().isEmpty())
        throw new IOException("Invalid English BART token index");
      _tokens[id] = entry.getKey();
    }
    bos = requireId("<s>");
    pad = requireId("<pad>");
    eos = requireId("</s>");
    unknown = requireId("<unk>");
    mask = requireId("<mask>");
  }

  private int requireId(String token) throws IOException
  {
    Integer id = _vocabulary.get(token);
    if (id == null)
      throw new IOException("Missing English BART special token " + token);
    return id;
  }

  int vocabularySize()
  {
    return _tokens.length;
  }

  private static Map<String, Integer> readVocabulary(File file) throws IOException
  {
    if (file.length() > MAX_VOCAB_BYTES)
      throw new IOException("English BART vocabulary is too large");
    StringBuilder json = new StringBuilder();
    try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))
    {
      char[] buffer = new char[16384];
      int read;
      while ((read = reader.read(buffer)) != -1)
        json.append(buffer, 0, read);
    }
    try
    {
      JSONObject object = new JSONObject(json.toString());
      if (object.length() < 5 || object.length() > MAX_VOCABULARY)
        throw new IOException("Unexpected English BART vocabulary size");
      Map<String, Integer> vocabulary = new HashMap<>(object.length() * 2);
      for (Iterator<String> keys = object.keys(); keys.hasNext();)
      {
        String token = keys.next();
        vocabulary.put(token, object.getInt(token));
      }
      return vocabulary;
    }
    catch (JSONException ex)
    {
      throw new IOException("Invalid English BART vocabulary", ex);
    }
  }

  private static Map<String, Integer> readMerges(File file) throws IOException
  {
    if (file.length() > MAX_MERGES_BYTES)
      throw new IOException("English BART merges are too large");
    Map<String, Integer> ranks = new HashMap<>();
    try (BufferedReader reader = new BufferedReader(new InputStreamReader(
        new FileInputStream(file), StandardCharsets.UTF_8)))
    {
      String line = reader.readLine();
      if (line == null || !line.startsWith("#version:"))
        throw new IOException("Invalid English BART merges header");
      while ((line = reader.readLine()) != null)
      {
        if (line.isEmpty())
          continue;
        int delimiter = line.indexOf(' ');
        if (delimiter <= 0 || delimiter != line.lastIndexOf(' ') || delimiter == line.length() - 1
            || ranks.put(line, ranks.size()) != null)
          throw new IOException("Invalid English BART merge rule");
      }
    }
    if (ranks.size() != 50000)
      throw new IOException("Unexpected English BART merge table size");
    return ranks;
  }

  @Override
  public long[] encode(String text)
  {
    if (text.length() > MAX_TEXT_LENGTH)
      return null;
    long[] tokens = new long[BartSentenceTokenizer.CONTEXT];
    tokens[0] = bos;
    int length = 1;
    Matcher matcher = PIECES.matcher(text);
    while (matcher.find())
    {
      byte[] bytes = matcher.group().getBytes(StandardCharsets.UTF_8);
      if (bytes.length > MAX_CHUNK_BYTES)
        return null;
      List<String> pieces = new ArrayList<>(bytes.length);
      for (byte value : bytes)
        pieces.add(String.valueOf(BYTE_SYMBOLS[value & 0xFF]));
      merge(pieces);
      for (String piece : pieces)
      {
        Integer id = _vocabulary.get(piece);
        if (id == null || length == tokens.length - 1)
          return null;
        tokens[length++] = id;
      }
    }
    tokens[length++] = eos;
    return Arrays.copyOf(tokens, length);
  }

  private void merge(List<String> pieces)
  {
    while (pieces.size() > 1)
    {
      int bestRank = Integer.MAX_VALUE;
      int bestIndex = -1;
      for (int i = 0; i + 1 < pieces.size(); i++)
      {
        Integer rank = _merges.get(pieces.get(i) + " " + pieces.get(i + 1));
        if (rank != null && rank < bestRank)
        {
          bestRank = rank;
          bestIndex = i;
        }
      }
      if (bestIndex < 0)
        return;
      String left = pieces.get(bestIndex);
      String right = pieces.get(bestIndex + 1);
      for (int i = 0; i + 1 < pieces.size(); i++)
      {
        if (!left.equals(pieces.get(i)) || !right.equals(pieces.get(i + 1)))
          continue;
        pieces.set(i, left + right);
        pieces.remove(i + 1);
      }
    }
  }

  @Override
  public String decode(long[] ids)
  {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    // The English checkpoint starts generation with EOS as the decoder seed.
    for (int i = 1; i < ids.length; i++)
    {
      long id = ids[i];
      if (id == eos)
        break;
      if (id == unknown || id < 0 || id >= _tokens.length)
        return null;
      if (id == bos || id == pad || id == mask)
        continue;
      String token = _tokens[(int)id];
      for (int j = 0; j < token.length(); j++)
      {
        char symbol = token.charAt(j);
        if (symbol >= SYMBOL_BYTES.length || SYMBOL_BYTES[symbol] < 0)
          return null;
        bytes.write(SYMBOL_BYTES[symbol]);
      }
    }
    if (bytes.size() == 0)
      return null;
    try
    {
      return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
    }
    catch (CharacterCodingException ex)
    {
      return null;
    }
  }

  private static char[] byteSymbols()
  {
    char[] symbols = new char[256];
    char extra = 256;
    for (int i = 0; i < symbols.length; i++)
      symbols[i] = (i >= 33 && i <= 126 || i >= 161 && i <= 172 || i >= 174)
        ? (char)i : extra++;
    return symbols;
  }

  private static int[] symbolBytes()
  {
    int[] bytes = new int[512];
    Arrays.fill(bytes, -1);
    for (int i = 0; i < BYTE_SYMBOLS.length; i++)
      bytes[BYTE_SYMBOLS[i]] = i;
    return bytes;
  }
}
