package juloo.keyboard2.sentence;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxTensorLike;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.FloatBuffer;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Local CPU inference for the supported BART encoder and merged decoder checkpoints. */
public final class CzechSentenceModel implements AutoCloseable
{
  public static final int MAX_PROPOSALS = 3;
  private static final int BEAMS = 4;
  private static final String[] CACHE_KINDS = {"decoder.key", "decoder.value", "encoder.key", "encoder.value"};

  private final OrtEnvironment _environment;
  private final OrtSession _encoder;
  private final OrtSession _decoder;
  private final BartModelSpec _spec;

  public static CzechSentenceModel open(File pack) throws IOException, OrtException
  {
    BartModelSpec spec = BartModelSpec.read(pack);
    OrtEnvironment environment = OrtEnvironment.getEnvironment();
    try (OrtSession.SessionOptions options = new OrtSession.SessionOptions())
    {
      options.setIntraOpNumThreads(3);
      options.setInterOpNumThreads(1);
      OrtSession encoder = environment.createSession(new File(pack, "encoder_model.onnx").getPath(), options);
      try
      {
        OrtSession decoder = environment.createSession(
            new File(pack, "decoder_model_merged.onnx").getPath(), options);
        return new CzechSentenceModel(environment, encoder, decoder, spec);
      }
      catch (OrtException | RuntimeException | LinkageError | OutOfMemoryError error)
      {
        try
        {
          encoder.close();
        }
        catch (OrtException closeError)
        {
          error.addSuppressed(closeError);
        }
        throw error;
      }
    }
  }

  private CzechSentenceModel(OrtEnvironment environment, OrtSession encoder, OrtSession decoder,
      BartModelSpec spec)
  {
    _environment = environment;
    _encoder = encoder;
    _decoder = decoder;
    _spec = spec;
  }

  public boolean usesUdpipe()
  {
    return _spec.usesUdpipe;
  }

  /** Return the best correction for the supplied sentence. */
  public String correct(String sentence) throws IOException, OrtException
  {
    List<String> proposals = correct(sentence, 1);
    return proposals.isEmpty() ? null : proposals.get(0);
  }

  /** Return ranked proposals from one beam search. Czech input uses space-separated UDPipe tokens. */
  public List<String> correct(String sentence, int maxProposals) throws IOException, OrtException
  {
    long[] input = _spec.tokenizer.encode(sentence);
    if (input == null || input.length <= 2 || input.length > _spec.context)
      return Collections.emptyList();

    long[] mask = new long[input.length];
    Arrays.fill(mask, 1);
    Map<String, OnnxTensorLike> inputs = new HashMap<>();
    try (OnnxTensor ids = OnnxTensor.createTensor(_environment, new long[][] {input});
         OnnxTensor attention = OnnxTensor.createTensor(_environment, new long[][] {mask}))
    {
      inputs.put("input_ids", ids);
      inputs.put("attention_mask", attention);
      try (OrtSession.Result result = _encoder.run(inputs))
      {
        return generate(tensor(result, "last_hidden_state"), mask, maxProposals);
      }
    }
  }

  private List<String> generate(OnnxTensor encoded, long[] mask, int maxProposals)
      throws IOException, OrtException
  {
    Map<String, OnnxTensor> cache = new HashMap<>();
    long[][] beamMask = new long[BEAMS][];
    Arrays.fill(beamMask, mask);
    try (OnnxTensor hidden = gather(encoded, new int[BEAMS], 1, mask.length, _spec.heads * _spec.headSize);
         OnnxTensor attention = OnnxTensor.createTensor(_environment, beamMask);
         OnnxTensor firstStep = OnnxTensor.createTensor(_environment, new boolean[] {false});
         OnnxTensor cachedStep = OnnxTensor.createTensor(_environment, new boolean[] {true});
         OnnxTensor dummy = OnnxTensor.createTensor(_environment,
             FloatBuffer.allocate(BEAMS * _spec.heads * _spec.headSize),
             new long[] {BEAMS, _spec.heads, 1, _spec.headSize}))
    {
      Map<String, OnnxTensorLike> inputs = new HashMap<>();
      inputs.put("encoder_hidden_states", hidden);
      inputs.put("encoder_attention_mask", attention);
      Beam[] beams = new Beam[BEAMS];
      beams[0] = new Beam(new long[] {_spec.decoderStart}, 0);
      CompletedProposals finished = new CompletedProposals(maxProposals, _spec.earlyStopping);
      int stop = Math.min(_spec.context, mask.length + 32);
      for (int step = 1; step < stop; step++)
      {
        if (Thread.currentThread().isInterrupted())
          throw new InterruptedIOException("Sentence inference interrupted");
        long[][] ids = new long[BEAMS][1];
        for (int i = 0; i < BEAMS; i++)
          ids[i][0] = beams[i] == null ? _spec.decoderStart : beams[i].tokens[step - 1];
        boolean first = step == 1;
        inputs.put("use_cache_branch", first ? firstStep : cachedStep);
        for (int layer = 0; layer < _spec.layers; layer++)
          for (String kind : CACHE_KINDS)
          {
            String name = layer + "." + kind;
            inputs.put("past_key_values." + name, first ? dummy : cache.get(name));
          }

        try (OnnxTensor token = OnnxTensor.createTensor(_environment, ids))
        {
          inputs.put("input_ids", token);
          try (OrtSession.Result decoded = _decoder.run(inputs))
          {
            FloatBuffer logits = readTensor(tensor(decoded, "logits"), BEAMS, 1, _spec.vocabularySize);
            List<Choice> choices = nextChoices(logits, beams, step);
            Beam[] next = new Beam[BEAMS];
            int[] parents = new int[BEAMS];
            int count = 0;
            for (int rank = 0; rank < choices.size() && count < BEAMS; rank++)
            {
              Choice choice = choices.get(rank);
              long[] tokens = Arrays.copyOf(beams[choice.parent].tokens, step + 1);
              tokens[step] = choice.token;
              Beam candidate = new Beam(tokens, choice.score);
              if (choice.token == _spec.eos)
              {
                if (rank < BEAMS)
                  finished.add(_spec.tokenizer.decode(tokens), candidate.normalizedScore());
              }
              else
              {
                parents[count] = choice.parent;
                next[count++] = candidate;
              }
            }
            if (count == 0 || finished.canStop(next[0].normalizedScore()))
              break;
            beams = next;
            for (int layer = 0; layer < _spec.layers; layer++)
              for (String kind : CACHE_KINDS)
              {
                boolean crossAttention = kind.startsWith("encoder.");
                if (!first && crossAttention)
                  continue; // Cross-attention keys are identical across beams.
                String name = layer + "." + kind;
                OnnxTensor updated = gather(tensor(decoded, "present." + name), parents,
                    BEAMS, _spec.heads, crossAttention ? mask.length : step, _spec.headSize);
                OnnxTensor previous = cache.put(name, updated);
                if (previous != null)
                  previous.close();
              }
          }
        }
      }
      return finished.texts();
    }
    finally
    {
      for (OnnxTensor value : cache.values())
        value.close();
    }
  }

  private List<Choice> nextChoices(FloatBuffer logits, Beam[] beams, int step)
  {
    if (_spec.forcedBos >= 0 && step == 1)
      return Collections.singletonList(new Choice(0, _spec.forcedBos, 0));
    int width = _spec.vocabularySize;
    PriorityQueue<Choice> best = new PriorityQueue<>(2 * BEAMS,
        (left, right) -> Double.compare(left.score, right.score));
    for (int beam = 0; beam < BEAMS; beam++)
    {
      if (beams[beam] == null)
        continue;
      int offset = beam * width;
      float max = Float.NEGATIVE_INFINITY;
      for (int token = 0; token < width; token++)
        max = Math.max(max, logits.get(offset + token));
      double total = 0;
      for (int token = 0; token < width; token++)
        total += Math.exp(logits.get(offset + token) - max);
      double base = beams[beam].score - max - Math.log(total);
      for (int token = 0; token < width; token++)
      {
        if (token == _spec.bos || token == _spec.pad || token == _spec.unknown || token == _spec.mask)
          continue;
        double score = base + logits.get(offset + token);
        if (best.size() < 2 * BEAMS || score > best.peek().score)
        {
          if (repeatsNgram(beams[beam].tokens, token, _spec.noRepeatNgram))
            continue;
          if (best.size() == 2 * BEAMS)
            best.remove();
          best.add(new Choice(beam, token, score));
        }
      }
    }
    List<Choice> ranked = new ArrayList<>(best);
    Collections.sort(ranked, (left, right) -> Double.compare(right.score, left.score));
    return ranked;
  }

  static boolean repeatsNgram(long[] prefix, long next, int size)
  {
    int end = prefix.length;
    if (size == 0 || end < size)
      return false;
    int suffix = end - size + 1;
    for (int i = 0; i + size <= end; i++)
    {
      if (prefix[i + size - 1] != next)
        continue;
      int equal = 0;
      while (equal < size - 1 && prefix[i + equal] == prefix[suffix + equal])
        equal++;
      if (equal == size - 1)
        return true;
    }
    return false;
  }

  private static FloatBuffer readTensor(OnnxTensor tensor, long... shape) throws IOException
  {
    if (!Arrays.equals(tensor.getInfo().getShape(), shape))
      throw new IOException("Unexpected sentence model tensor shape");
    FloatBuffer data = tensor.getFloatBuffer();
    long count = 1;
    for (long size : shape)
      count *= size;
    if (data == null || data.remaining() != count)
      throw new IOException("Unexpected sentence model tensor format");
    return data;
  }

  private OnnxTensor gather(OnnxTensor tensor, int[] parents, long... shape)
      throws IOException, OrtException
  {
    FloatBuffer source = readTensor(tensor, shape);
    int rowSize = source.remaining() / (int)shape[0];
    FloatBuffer selected = FloatBuffer.allocate(parents.length * rowSize);
    for (int parent : parents)
    {
      source.limit((parent + 1) * rowSize);
      source.position(parent * rowSize);
      selected.put(source);
    }
    selected.flip();
    shape[0] = parents.length;
    return OnnxTensor.createTensor(_environment, selected, shape);
  }

  private static OnnxTensor tensor(OrtSession.Result values, String name) throws IOException
  {
    OnnxValue value = values.get(name).orElse(null);
    if (!(value instanceof OnnxTensor))
      throw new IOException("Unexpected sentence model tensor: " + name);
    return (OnnxTensor)value;
  }

  @Override
  public void close() throws OrtException
  {
    try
    {
      _decoder.close();
    }
    finally
    {
      _encoder.close();
    }
  }

  /** Keep only the best scoring beams for each distinct decoded sentence. */
  static final class CompletedProposals
  {
    private final int _limit;
    private final boolean _earlyStopping;
    private final List<Proposal> _best = new ArrayList<>();
    private int _finished;

    CompletedProposals(int limit)
    {
      this(limit, false);
    }

    CompletedProposals(int limit, boolean earlyStopping)
    {
      _limit = Math.max(1, Math.min(MAX_PROPOSALS, limit));
      _earlyStopping = earlyStopping;
    }

    void add(String text, double score)
    {
      _finished++;
      if (text == null)
        return;
      String key = Normalizer.normalize(text.trim().replaceAll("\\s+", " "), Normalizer.Form.NFC);
      if (key.isEmpty())
        return;
      for (int i = 0; i < _best.size(); i++)
      {
        Proposal previous = _best.get(i);
        if (!previous.key.equals(key))
          continue;
        if (previous.score >= score)
          return;
        _best.remove(i);
        break;
      }
      _best.add(new Proposal(key, text, score));
      Collections.sort(_best, (left, right) -> Double.compare(right.score, left.score));
      if (_best.size() > _limit)
        _best.remove(_limit);
    }

    boolean canStop(double bestLiveScore)
    {
      return _finished >= BEAMS && _best.size() == _limit
        && (_earlyStopping || _best.get(_limit - 1).score >= bestLiveScore);
    }

    List<String> texts()
    {
      List<String> texts = new ArrayList<>(_best.size());
      for (Proposal proposal : _best)
        texts.add(proposal.text);
      return texts;
    }
  }

  private static final class Proposal
  {
    final String key;
    final String text;
    final double score;

    Proposal(String key, String text, double score)
    {
      this.key = key;
      this.text = text;
      this.score = score;
    }
  }

  private static final class Beam
  {
    final long[] tokens;
    final double score;
    Beam(long[] tokens, double score) { this.tokens = tokens; this.score = score; }
    double normalizedScore() { return score / Math.max(1, tokens.length - 1); }
  }

  private static final class Choice
  {
    final int parent;
    final int token;
    final double score;
    Choice(int parent, int token, double score) { this.parent = parent; this.token = token; this.score = score; }
  }
}
