package juloo.keyboard2;

import java.util.Arrays;

/** NeMo's 16 kHz log-mel frontend. Output is [1, mel, time], as the ONNX encoder expects. */
final class ParakeetFeatures
{
  static final int RATE = 16000, HOP = 160;
  private static final int WINDOW = 400, FFT = 512;
  final int bins;
  private final int[][] indices;
  private final double[][] weights;
  private final double[] window = new double[WINDOW];
  private final double[] cos = new double[FFT / 2], sin = new double[FFT / 2];
  private final int[] reversed = new int[FFT];

  ParakeetFeatures(int bins)
  {
    this.bins = bins;
    indices = new int[bins][];
    weights = new double[bins][];
    // Slaney's linear mel scale below 1 kHz and logarithmic scale above it.
    double maxMel = 15 + Math.log(8) * 27 / Math.log(6.4);
    double[] edges = new double[bins + 2];
    for (int i = 0; i < edges.length; i++)
    {
      double mel = maxMel * i / (bins + 1);
      edges[i] = mel <= 15 ? mel * (200.0 / 3)
          : 1000 * Math.exp((mel - 15) * Math.log(6.4) / 27);
    }
    for (int b = 0; b < bins; b++)
    {
      int first = Math.max(0, (int)Math.ceil(edges[b] * FFT / RATE));
      int end = Math.min(FFT / 2, (int)Math.floor(edges[b + 2] * FFT / RATE));
      indices[b] = new int[Math.max(0, end - first + 1)];
      weights[b] = new double[indices[b].length];
      for (int j = 0; j < indices[b].length; j++)
      {
        int k = first + j;
        double hz = (double)k * RATE / FFT;
        indices[b][j] = k;
        weights[b][j] = Math.max(0, Math.min(
            (hz - edges[b]) / (edges[b + 1] - edges[b]),
            (edges[b + 2] - hz) / (edges[b + 2] - edges[b + 1])))
            * 2 / (edges[b + 2] - edges[b]);
      }
    }
    for (int n = 0; n < WINDOW; n++)
      window[n] = .5 - .5 * Math.cos(2 * Math.PI * n / (WINDOW - 1));
    for (int i = 0; i < FFT / 2; i++)
    {
      cos[i] = Math.cos(2 * Math.PI * i / FFT);
      sin[i] = -Math.sin(2 * Math.PI * i / FFT);
    }
    for (int i = 0; i < FFT; i++)
      reversed[i] = Integer.reverse(i) >>> (32 - Integer.numberOfTrailingZeros(FFT));
  }

  float[] extract(short[] pcm)
  {
    int frames = pcm.length / HOP;
    if (frames < 2)
      throw new IllegalArgumentException("Dictation audio is too short.");
    float[] mels = new float[bins * frames];
    double[] re = new double[FFT], im = new double[FFT];
    for (int t = 0; t < frames; t++)
    {
      Arrays.fill(re, 0);
      Arrays.fill(im, 0);
      int start = t * HOP - WINDOW / 2;
      for (int n = 0; n < WINDOW; n++)
      {
        int s = start + n;
        if (s >= 0 && s < pcm.length)
        {
          double sample = pcm[s] - (s > 0 ? .97 * pcm[s - 1] : 0);
          re[reversed[n]] = sample * window[n] / 32768;
        }
      }
      fft(re, im);
      for (int k = 0; k <= FFT / 2; k++)
        re[k] = re[k] * re[k] + im[k] * im[k];
      for (int b = 0; b < bins; b++)
      {
        double energy = 0;
        for (int j = 0; j < indices[b].length; j++)
          energy += weights[b][j] * re[indices[b][j]];
        mels[b * frames + t] = (float)Math.log(energy + 0x1.0p-24);
      }
    }
    for (int b = 0; b < bins; b++)
    {
      int base = b * frames;
      double sum = 0, variance = 0;
      for (int t = 0; t < frames; t++)
        sum += mels[base + t];
      double mean = sum / frames;
      for (int t = 0; t < frames; t++)
      {
        double diff = mels[base + t] - mean;
        variance += diff * diff;
      }
      double scale = 1 / (Math.sqrt(variance / (frames - 1)) + 1e-5);
      for (int t = 0; t < frames; t++)
        mels[base + t] = (float)((mels[base + t] - mean) * scale);
    }
    return mels;
  }

  private void fft(double[] re, double[] im)
  {
    for (int size = 2; size <= FFT; size *= 2)
      for (int base = 0; base < FFT; base += size)
        for (int j = 0; j < size / 2; j++)
        {
          int left = base + j, right = left + size / 2;
          int twiddle = j * (FFT / size);
          double r = re[right] * cos[twiddle] - im[right] * sin[twiddle];
          double i = re[right] * sin[twiddle] + im[right] * cos[twiddle];
          re[right] = re[left] - r;
          im[right] = im[left] - i;
          re[left] += r;
          im[left] += i;
        }
  }
}
