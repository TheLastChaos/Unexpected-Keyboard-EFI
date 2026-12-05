package juloo.keyboard2;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/** CPU inference for the three-graph sherpa-onnx export of a NeMo Parakeet TDT transducer. */
final class ParakeetModel implements AutoCloseable
{
  private final OrtEnvironment env = OrtEnvironment.getEnvironment();
  private OrtSession encoder, decoder, joiner;
  private final String[] encoderInputs, decoderInputs, joinerInputs, vocabulary;
  private final int stateLayers, stateWidth;
  private final ParakeetFeatures frontend;

  ParakeetModel(File directory) throws OrtException, IOException
  {
    this(new File(directory, "encoder.int8.onnx"), new File(directory, "decoder.int8.onnx"),
        new File(directory, "joiner.int8.onnx"), new File(directory, "tokens.txt"));
  }

  ParakeetModel(File encoderFile, File decoderFile, File joinerFile, File tokens)
      throws OrtException, IOException
  {
    vocabulary = readVocabulary(tokens);
    boolean initialized = false;
    try (OrtSession.SessionOptions options = new OrtSession.SessionOptions())
    {
      options.setIntraOpNumThreads(Math.min(4, Runtime.getRuntime().availableProcessors()));
      options.setInterOpNumThreads(1);
      options.setCPUArenaAllocator(false);
      options.setMemoryPatternOptimization(false);
      options.addConfigEntry("session.intra_op.allow_spinning", "0");
      encoder = env.createSession(encoderFile.getAbsolutePath(), options);
      decoder = env.createSession(decoderFile.getAbsolutePath(), options);
      joiner = env.createSession(joinerFile.getAbsolutePath(), options);
      encoderInputs = inputs(encoder, 2, 2);
      decoderInputs = inputs(decoder, 4, 4);
      joinerInputs = inputs(joiner, 2, 1);
      Map<String, String> meta = encoder.getMetadata().getCustomMetadata();
      if (!"per_feature".equals(meta.get("normalize_type")) ||
          number(meta, "vocab_size", 1, 200000) != vocabulary.length - 1)
        throw new IOException("Model normalization or vocabulary does not match Parakeet TDT.");
      stateLayers = number(meta, "pred_rnn_layers", 1, 8);
      stateWidth = number(meta, "pred_hidden", 1, 4096);
      long[] featureShape = ((TensorInfo)encoder.getInputInfo().get(encoderInputs[0]).getInfo()).getShape();
      if (featureShape.length != 3 || (featureShape[1] != 80 && featureShape[1] != 128))
        throw new IOException("Expected a Parakeet encoder with 80 or 128 mel filters.");
      long[] logits = ((TensorInfo)joiner.getOutputInfo().values().iterator().next().getInfo()).getShape();
      if (logits.length != 4 || logits[3] != vocabulary.length + 5)
        throw new IOException("Expected a Parakeet TDT joiner with five token durations.");
      frontend = new ParakeetFeatures((int)featureShape[1]);
      initialized = true;
    }
    finally { if (!initialized) close(); }
  }

  private static String[] inputs(OrtSession session, int nInputs, int nOutputs) throws IOException
  {
    if (session.getNumInputs() != nInputs || session.getNumOutputs() != nOutputs)
      throw new IOException("The speech model has an incompatible ONNX graph.");
    return session.getInputNames().toArray(new String[nInputs]);
  }

  private static int number(Map<String, String> fields, String key, int min, int max)
      throws IOException
  {
    try
    {
      int value = Integer.parseInt(fields.get(key));
      if (value >= min && value <= max) return value;
    }
    catch (NumberFormatException ignored) {}
    throw new IOException("Invalid Parakeet model metadata: " + key);
  }

  private static String[] readVocabulary(File file) throws IOException
  {
    if (file.length() > 8 * 1024 * 1024)
      throw new IOException("The speech vocabulary is too large.");
    ArrayList<String> entries = new ArrayList<>();
    try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file),
        StandardCharsets.UTF_8)))
    {
      String line;
      while ((line = r.readLine()) != null)
      {
        line = line.trim();
        int split = Math.max(line.lastIndexOf(' '), line.lastIndexOf('\t'));
        if (split <= 0 || !Integer.toString(entries.size()).equals(line.substring(split + 1)))
          throw new IOException("Invalid word-piece IDs in speech vocabulary.");
        entries.add(line.substring(0, split).trim());
      }
    }
    if (entries.isEmpty() || !"<blk>".equals(entries.get(entries.size() - 1)))
      throw new IOException("The speech vocabulary is missing its final blank token.");
    return entries.toArray(new String[0]);
  }

  String transcribe(short[] pcm) throws OrtException, IOException
  {
    int frames = pcm.length / ParakeetFeatures.HOP;
    try (OnnxTensor mel = floats(frontend.extract(pcm), 1, frontend.bins, frames);
         OnnxTensor length = OnnxTensor.createTensor(env, LongBuffer.wrap(new long[]{ frames }), new long[]{ 1 });
         OrtSession.Result encoded = run(encoder, encoderInputs, mel, length))
    {
      OnnxTensor output = (OnnxTensor)encoded.get(0);
      long[] shape = output.getInfo().getShape();
      if (shape.length != 3 || shape[0] != 1 || shape[1] <= 0 || shape[1] > 4096 ||
          shape[2] <= 0 || shape[2] > frames)
        throw new IOException("Unexpected Parakeet encoder output dimensions.");
      int width = (int)shape[1], stride = (int)shape[2];
      int valid = (int)((OnnxTensor)encoded.get(1)).getLongBuffer().get(0);
      if (valid < 0 || valid > stride)
        throw new IOException("Invalid encoded speech length.");
      return greedy(output.getFloatBuffer(), width, stride, valid);
    }
  }

  private String greedy(FloatBuffer encoded, int width, int stride, int valid)
      throws OrtException, IOException
  {
    final int blank = vocabulary.length - 1;
    float[] frame = new float[width];
    StringBuilder result = new StringBuilder();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (OnnxTensor zero = floats(new float[stateLayers * stateWidth], stateLayers, 1, stateWidth))
    {
      OrtSession.Result prediction = predict(blank, zero, zero);
      try
      {
        int repeated = 0;
        for (int t = 0; t < valid;)
        {
          for (int i = 0; i < width; i++) frame[i] = encoded.get(i * stride + t);
          int token, duration;
          try (OnnxTensor step = floats(frame, 1, width, 1);
               OrtSession.Result joined = run(joiner, joinerInputs, step, (OnnxTensor)prediction.get(0)))
          {
            FloatBuffer logits = ((OnnxTensor)joined.get(0)).getFloatBuffer();
            if (logits.remaining() != vocabulary.length + 5)
              throw new IOException("Invalid number of TDT token or duration scores.");
            token = argmax(logits, 0, vocabulary.length);
            duration = argmax(logits, vocabulary.length, logits.limit()) - vocabulary.length;
          }
          if (token != blank)
          {
            appendPiece(result, bytes, vocabulary[token]);
            OrtSession.Result next = predict(token, (OnnxTensor)prediction.get(2),
                (OnnxTensor)prediction.get(3));
            prediction.close();
            prediction = next;
          }
          // TDT can emit multiple pieces in the same frame when its predicted duration is zero.
          if (duration == 0 && (token == blank || ++repeated == 10)) duration = 1;
          if (duration > 0) repeated = 0;
          t += duration;
        }
      }
      finally { prediction.close(); }
    }
    flushBytes(result, bytes);
    return result.toString().trim();
  }

  private static void appendPiece(StringBuilder text, ByteArrayOutputStream bytes, String piece)
  {
    if (piece.length() == 6 && piece.startsWith("<0x") && piece.endsWith(">"))
    {
      int a = Character.digit(piece.charAt(3), 16), b = Character.digit(piece.charAt(4), 16);
      if (a >= 0 && b >= 0) { bytes.write(a * 16 + b); return; }
    }
    flushBytes(text, bytes);
    if (!piece.startsWith("<") || !piece.endsWith(">")) text.append(piece.replace('▁', ' '));
  }

  private static void flushBytes(StringBuilder text, ByteArrayOutputStream bytes)
  {
    if (bytes.size() > 0)
    {
      text.append(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
      bytes.reset();
    }
  }

  private static int argmax(FloatBuffer values, int first, int end)
  {
    int best = first;
    for (int i = first + 1; i < end; i++)
      if (values.get(i) > values.get(best)) best = i;
    return best;
  }

  private OrtSession.Result predict(int token, OnnxTensor hidden, OnnxTensor cell) throws OrtException
  {
    try (OnnxTensor target = OnnxTensor.createTensor(env, IntBuffer.wrap(new int[]{token}), new long[]{1, 1});
         OnnxTensor length = OnnxTensor.createTensor(env, IntBuffer.wrap(new int[]{1}), new long[]{1}))
    {
      return run(decoder, decoderInputs, target, length, hidden, cell);
    }
  }

  private OnnxTensor floats(float[] data, long... shape) throws OrtException
  {
    return OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape);
  }

  private static OrtSession.Result run(OrtSession session, String[] names, OnnxTensor... values)
      throws OrtException
  {
    Map<String, OnnxTensor> feeds = new HashMap<>();
    for (int i = 0; i < values.length; i++) feeds.put(names[i], values[i]);
    return session.run(feeds);
  }

  @Override public void close() throws OrtException
  {
    try { if (joiner != null) joiner.close(); }
    finally
    {
      try { if (decoder != null) decoder.close(); }
      finally { if (encoder != null) encoder.close(); }
    }
  }
}
