package juloo.keyboard2.sentence;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.json.JSONException;
import org.json.JSONObject;

/** Validates the runtime contract before opening an inference session. */
final class BartModelSpec
{
  private static final String CZECH_MODEL = "ufal/transformer-base-geccc-mate";
  private static final String CZECH_REVISION = "86338eff14fd318c3e8875c911f0778563b4b3b7";
  private static final String ENGLISH_MODEL = "gotutiyan/gec-bart-base";
  private static final String ENGLISH_REVISION = "bb878d72a696f9ea56d9854a27a48027e2eb3874";
  private static final long MAX_CONFIG_BYTES = 64 * 1024;

  final BartSentenceTokenizer tokenizer;
  final boolean usesUdpipe;
  final int heads;
  final int headSize;
  final int layers;
  final int vocabularySize;
  final int context;
  final int decoderStart;
  final int bos;
  final int pad;
  final int eos;
  final int unknown;
  final int mask;
  final int forcedBos;
  final int noRepeatNgram;
  final boolean earlyStopping;

  private BartModelSpec(BartSentenceTokenizer tokenizer, boolean usesUdpipe, int heads, int headSize,
      int layers, int vocabularySize, int context, int decoderStart, int bos, int pad,
      int eos, int unknown, int mask, int forcedBos, int noRepeatNgram, boolean earlyStopping)
  {
    this.tokenizer = tokenizer;
    this.usesUdpipe = usesUdpipe;
    this.heads = heads;
    this.headSize = headSize;
    this.layers = layers;
    this.vocabularySize = vocabularySize;
    this.context = context;
    this.decoderStart = decoderStart;
    this.bos = bos;
    this.pad = pad;
    this.eos = eos;
    this.unknown = unknown;
    this.mask = mask;
    this.forcedBos = forcedBos;
    this.noRepeatNgram = noRepeatNgram;
    this.earlyStopping = earlyStopping;
  }

  static BartModelSpec read(File pack) throws IOException
  {
    File manifest = new File(pack, "model.properties");
    if (!manifest.isFile() || manifest.length() > 4096)
      throw new IOException("Invalid sentence model manifest");
    Properties properties = new Properties();
    try (InputStream stream = new FileInputStream(manifest))
    {
      properties.load(stream);
    }
    String model = properties.getProperty("model");
    String revision = properties.getProperty("revision");
    String format = properties.getProperty("format");
    if (CZECH_MODEL.equals(model) && CZECH_REVISION.equals(revision) && "1".equals(format))
    {
      // Format 1 shipped these pinned constants before config.json was included in packs.
      return new BartModelSpec(new CzechWordPiece(new File(pack, "vocab.txt")), true, 8, 64, 6,
          CzechWordPiece.VOCABULARY, BartSentenceTokenizer.CONTEXT, CzechWordPiece.BEGIN,
          CzechWordPiece.BEGIN, CzechWordPiece.PAD, CzechWordPiece.END, CzechWordPiece.UNKNOWN,
          4, -1, 0, false);
    }
    if (!ENGLISH_MODEL.equals(model) || !ENGLISH_REVISION.equals(revision)
        || !"2".equals(format) || !"en".equals(properties.getProperty("language")))
      throw new IOException("Unsupported sentence checkpoint");
    try
    {
      return english(readConfig(pack, "config.json"), readConfig(pack, "generation_config.json"),
          new EnglishByteBpe(pack));
    }
    catch (JSONException ex)
    {
      throw new IOException("Invalid English model configuration", ex);
    }
  }

  private static BartModelSpec english(JSONObject config, JSONObject generation, EnglishByteBpe tokenizer)
      throws IOException
  {
    if (!"bart".equals(config.optString("model_type")) || !config.optBoolean("is_encoder_decoder"))
      throw new IOException("Expected an encoder-decoder BART model");
    int heads = configInt(config, "decoder_attention_heads", 1, 32);
    int hidden = configInt(config, "d_model", 1, 2048);
    int layers = configInt(config, "decoder_layers", 1, 12);
    int vocabulary = configInt(config, "vocab_size", 5, EnglishByteBpe.MAX_VOCABULARY);
    int context = Math.min(configInt(config, "max_position_embeddings", 8, 4096),
        BartSentenceTokenizer.CONTEXT);
    if (hidden % heads != 0 || vocabulary != tokenizer.vocabularySize())
      throw new IOException("Incompatible English BART dimensions");

    int lastToken = vocabulary - 1;
    int bos = token(config, generation, "bos_token_id", lastToken);
    int pad = token(config, generation, "pad_token_id", lastToken);
    int eos = token(config, generation, "eos_token_id", lastToken);
    int start = token(config, generation, "decoder_start_token_id", lastToken);
    int forceBos = generationInt(config, generation, "forced_bos_token_id", -1, -1, lastToken);
    int forceEos = generationInt(config, generation, "forced_eos_token_id", -1, -1, lastToken);
    int noRepeatNgram = generationInt(config, generation, "no_repeat_ngram_size", 0, 0, 8);
    generationInt(config, generation, "num_beams", 4, 4, 4);
    Object early = generationValue(config, generation, "early_stopping");
    if (early != null && early != JSONObject.NULL && !(early instanceof Boolean))
      throw new IOException("Invalid English model early-stopping setting");
    if (bos != tokenizer.bos || pad != tokenizer.pad || eos != tokenizer.eos
        || forceBos != -1 && forceBos != bos || forceEos != -1 && forceEos != eos)
      throw new IOException("English BART special tokens do not match its vocabulary");
    return new BartModelSpec(tokenizer, false, heads, hidden / heads, layers, vocabulary, context,
        start, bos, pad, eos, tokenizer.unknown, tokenizer.mask, forceBos, noRepeatNgram,
        Boolean.TRUE.equals(early));
  }

  private static JSONObject readConfig(File pack, String name) throws IOException, JSONException
  {
    File file = new File(pack, name);
    if (!file.isFile() || file.length() > MAX_CONFIG_BYTES)
      throw new IOException("Invalid English model configuration file: " + name);
    StringBuilder json = new StringBuilder();
    try (InputStreamReader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))
    {
      char[] buffer = new char[4096];
      int read;
      while ((read = reader.read(buffer)) != -1)
        json.append(buffer, 0, read);
    }
    return new JSONObject(json.toString());
  }

  private static Object generationValue(JSONObject config, JSONObject generation, String key)
  {
    return generation.has(key) ? generation.opt(key) : config.opt(key);
  }

  private static int token(JSONObject config, JSONObject generation, String key, int max)
      throws IOException
  {
    return boundedInt(generationValue(config, generation, key), key, 0, max);
  }

  private static int generationInt(JSONObject config, JSONObject generation, String key,
      int defaultValue, int min, int max) throws IOException
  {
    Object value = generationValue(config, generation, key);
    return value == null || value == JSONObject.NULL ? defaultValue : boundedInt(value, key, min, max);
  }

  private static int configInt(JSONObject config, String key, int min, int max) throws IOException
  {
    return boundedInt(config.opt(key), key, min, max);
  }

  private static int boundedInt(Object value, String key, int min, int max) throws IOException
  {
    if (value instanceof Integer || value instanceof Long)
    {
      long number = ((Number)value).longValue();
      if (number >= min && number <= max)
        return (int)number;
    }
    throw new IOException("Unsupported English model setting: " + key);
  }
}
