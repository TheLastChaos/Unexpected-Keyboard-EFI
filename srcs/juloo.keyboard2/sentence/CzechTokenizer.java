package juloo.keyboard2.sentence;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Local UDPipe 1 Czech PDT tokenization with ranges in editor UTF-16 offsets. */
public final class CzechTokenizer implements AutoCloseable
{
  private static final String MODEL_FILE = "czech-pdt-ud-2.5-191206.udpipe";
  private long handle;

  public static final class Token
  {
    public final String text;
    public final int start;
    public final int end;

    private Token(String text, int start, int end)
    {
      this.text = text;
      this.start = start;
      this.end = end;
    }
  }

  private CzechTokenizer(long handle)
  {
    this.handle = handle;
  }

  public static CzechTokenizer open(File pack) throws IOException
  {
    if (!NativeLibrary.available)
      throw new IOException("UDPipe is unavailable on this device");
    File model = new File(pack, MODEL_FILE);
    if (!model.isFile())
      throw new IOException("The Czech PDT tokenizer is missing");
    long handle = openNative(model.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
    if (handle == 0)
      throw new IOException("Cannot load the Czech PDT tokenizer");
    return new CzechTokenizer(handle);
  }

  /** Tokenize a resolved sentence, keeping the source range of every token. */
  public synchronized List<Token> tokenize(String original) throws IOException
  {
    if (handle == 0)
      throw new IOException("The Czech PDT tokenizer is closed");
    if (original.isEmpty())
      return Collections.emptyList();

    int[] utf16 = codePointOffsets(original);
    int[] ranges = new int[(utf16.length - 1) * 2];
    byte[][] forms = tokenizeNative(handle, original.getBytes(StandardCharsets.UTF_8), ranges);
    if (forms == null || forms.length > ranges.length / 2)
      throw new IOException("Cannot map Czech PDT tokens to the editor");

    List<Token> tokens = new ArrayList<>(forms.length);
    int previousEnd = 0;
    for (int i = 0; i < forms.length; i++)
    {
      int start = ranges[i * 2];
      int end = ranges[i * 2 + 1];
      if (start < previousEnd || end <= start || end >= utf16.length)
        throw new IOException("Invalid Czech PDT token range");
      String word = new String(forms[i], StandardCharsets.UTF_8).replace(' ', '\u00a0');
      tokens.add(new Token(word, utf16[start], utf16[end]));
      previousEnd = end;
    }
    return Collections.unmodifiableList(tokens);
  }

  private static int[] codePointOffsets(String text) throws IOException
  {
    int[] offsets = new int[text.codePointCount(0, text.length()) + 1];
    int index = 0;
    for (int cursor = 0; cursor < text.length();)
    {
      int cp = text.codePointAt(cursor);
      if (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE)
        throw new IOException("The editor supplied an incomplete Unicode character");
      cursor += Character.charCount(cp);
      offsets[++index] = cursor;
    }
    return offsets;
  }

  @Override
  public synchronized void close()
  {
    if (handle != 0)
    {
      closeNative(handle);
      handle = 0;
    }
  }

  private static final class NativeLibrary
  {
    static final boolean available = load();

    private static boolean load()
    {
      try
      {
        System.loadLibrary("udpipe_jni");
        return true;
      }
      catch (UnsatisfiedLinkError unavailable)
      {
        return false;
      }
    }
  }

  private static native long openNative(byte[] path);
  private static native byte[][] tokenizeNative(long handle, byte[] input, int[] ranges);
  private static native void closeNative(long handle);
}
