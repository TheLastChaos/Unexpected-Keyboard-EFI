package juloo.keyboard2;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/** Desktop end-to-end check using the production frontend, model and decoder. */
public final class ParakeetSmoke
{
  public static void main(String[] args) throws Exception
  {
    if (args.length != 3)
      throw new IllegalArgumentException("Usage: ParakeetSmoke <model directory> <16 kHz PCM WAV> <expected phrase>");
    File dir = new File(args[0]);
    String prefix = new File(dir, "tokens.txt").exists() ? "" : "parakeet-ultra-";
    short[] pcm;
    try (AudioInputStream audio = AudioSystem.getAudioInputStream(new File(args[1])))
    {
      AudioFormat f = audio.getFormat();
      if (f.getSampleRate() != 16000 || f.getChannels() != 1 || f.getSampleSizeInBits() != 16 ||
          !AudioFormat.Encoding.PCM_SIGNED.equals(f.getEncoding()) || f.isBigEndian())
        throw new IllegalArgumentException("Expected 16 kHz mono signed PCM16 little endian WAV.");
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      byte[] block = new byte[8192];
      int count;
      while ((count = audio.read(block)) != -1) bytes.write(block, 0, count);
      pcm = new short[bytes.size() / 2];
      ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
    }
    try (ParakeetModel model = new ParakeetModel(new File(dir, prefix + "encoder.int8.onnx"),
        new File(dir, prefix + "decoder.int8.onnx"), new File(dir, prefix + "joiner.int8.onnx"),
        new File(dir, prefix + "tokens.txt")))
    {
      String actual = model.transcribe(pcm);
      System.out.println(actual);
      if (!normalize(actual).contains(normalize(args[2])))
        throw new AssertionError("Expected speech transcript to contain: " + args[2]);
    }
  }

  private static String normalize(String s)
  {
    return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
  }
}
