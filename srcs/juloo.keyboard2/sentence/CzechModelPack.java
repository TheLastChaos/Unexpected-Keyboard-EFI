package juloo.keyboard2.sentence;

import android.content.Context;
import android.os.Build;
import android.os.UserManager;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.net.ssl.HttpsURLConnection;

/** Validate the pack format and verify the archive digest for HTTPS downloads. */
public final class CzechModelPack
{
  private static final String MANIFEST = "model.properties";
  private static final String CONFIG = "config.json";
  private static final String GENERATION_CONFIG = "generation_config.json";
  private static final String UDPIPE_MODEL = "czech-pdt-ud-2.5-191206.udpipe";
  private static final String UDPIPE_SHA256 = "8ced138bf1c2121cf03d2494f08c663a8b27b5218fb9c322064a7d943ba02266";
  private static final String[] COMMON_FILES = {MANIFEST, "encoder_model.onnx",
      "decoder_model_merged.onnx", "LICENSE.txt"};

  private enum PackFormat
  {
    CZECH("cs", "1", "ufal/transformer-base-geccc-mate",
        "86338eff14fd318c3e8875c911f0778563b4b3b7", "czech-sentence-model-v1",
        700, "vocab.txt", UDPIPE_MODEL),
    ENGLISH("en", "2", "gotutiyan/gec-bart-base",
        "bb878d72a696f9ea56d9854a27a48027e2eb3874", "english-sentence-model-v1",
        1200, "vocab.json", "merges.txt", CONFIG, GENERATION_CONFIG);

    final String language;
    final String version;
    final String model;
    final String revision;
    final String cache;
    final long maxBytes;
    final Set<String> files;

    PackFormat(String language, String version, String model, String revision,
        String cache, int maxMiB, String... extraFiles)
    {
      this.language = language;
      this.version = version;
      this.model = model;
      this.revision = revision;
      this.cache = cache;
      this.maxBytes = maxMiB * 1024L * 1024L;
      this.files = new HashSet<>(Arrays.asList(COMMON_FILES));
      this.files.addAll(Arrays.asList(extraFiles));
    }
  }

  private CzechModelPack() {}

  /** Return the supported primary language for a locale tag, or null. */
  public static String supportedLanguage(String tag)
  {
    PackFormat format = formatFor(tag);
    return format == null ? null : format.language;
  }

  private static PackFormat formatFor(String tag)
  {
    if (tag == null || tag.isEmpty())
      return null;
    String language = Locale.forLanguageTag(tag.replace('_', '-')).getLanguage();
    for (PackFormat format : PackFormat.values())
      if (format.language.equals(language))
        return format;
    return null;
  }

  public static File installed(Context context, String language)
  {
    PackFormat format = formatFor(language);
    if (format == null || !cacheAccessible(context))
      return null;
    File pack = new File(context.getNoBackupFilesDir(), format.cache);
    return isComplete(pack, format) ? pack : null;
  }

  public static List<String> installedLanguages(Context context)
  {
    List<String> languages = new ArrayList<>();
    for (PackFormat format : PackFormat.values())
      if (installed(context, format.language) != null)
        languages.add(format.language);
    return languages;
  }

  private static boolean cacheAccessible(Context context)
  {
    if (Build.VERSION.SDK_INT < 24)
      return false;
    UserManager manager = context.getSystemService(UserManager.class);
    return manager != null && manager.isUserUnlocked();
  }

  private static boolean isComplete(File pack, PackFormat format)
  {
    for (String name : format.files)
      if (!new File(pack, name).isFile() || new File(pack, name).length() == 0)
        return false;
    return true;
  }

  /** Requires explicit user interaction in settings. This path never receives editor text. */
  public static void install(Context context, String language, String address, String sha256)
      throws IOException
  {
    requireCache(context);
    PackFormat format = requireFormat(language);
    if (installed(context, format.language) != null)
      return;
    byte[] expected = parseDigest(sha256);
    URL url = new URL(address);
    for (int redirects = 0; redirects < 5; redirects++)
    {
      if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null)
        throw new IOException("The sentence model pack must be downloaded over HTTPS");
      HttpsURLConnection connection = (HttpsURLConnection)url.openConnection();
      try
      {
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(30000);
        int status = connection.getResponseCode();
        if (status == 200)
        {
          try (InputStream input = connection.getInputStream())
          {
            installArchive(context, format, input, expected);
          }
          return;
        }
        String location = connection.getHeaderField("Location");
        if (status < 300 || status >= 400 || location == null)
          throw new IOException("The model pack server returned HTTP " + status);
        url = new URL(url, location);
      }
      finally
      {
        connection.disconnect();
      }
    }
    throw new IOException("Too many redirects for the model pack");
  }

  /** Import a ZIP explicitly selected on the device. The caller owns the stream. */
  public static void install(Context context, String language, InputStream input) throws IOException
  {
    installArchive(context, requireFormat(language), input, null);
  }

  private static PackFormat requireFormat(String language) throws IOException
  {
    PackFormat format = formatFor(language);
    if (format == null)
      throw new IOException("Unsupported sentence-model language");
    return format;
  }

  private static synchronized void installArchive(Context context, PackFormat format,
      InputStream input, byte[] expected) throws IOException
  {
    requireCache(context);
    if (installed(context, format.language) != null)
      return;

    File parent = context.getNoBackupFilesDir();
    if (!parent.isDirectory() && !parent.mkdirs())
      throw new IOException("Cannot create the model cache");
    File archive = File.createTempFile("sentence-model-", ".zip", parent);
    File extracted = null;
    try
    {
      MessageDigest digest = expected == null ? null : newDigest();
      copy(input, archive, format.maxBytes, digest);
      if (digest != null && !MessageDigest.isEqual(expected, digest.digest()))
        throw new IOException("The model pack SHA-256 does not match");

      extracted = File.createTempFile("sentence-model-", ".tmp", parent);
      if (!extracted.delete() || !extracted.mkdir())
        throw new IOException("Cannot create staging directory for the model pack");
      unpack(archive, extracted, format);
      verifyModel(extracted, format);

      File destination = new File(parent, format.cache);
      deleteTemp(destination); // Remove a previous incomplete model install, if one exists.
      if (!extracted.renameTo(destination))
        throw new IOException("Cannot activate the verified model pack");
    }
    finally
    {
      archive.delete();
      deleteTemp(extracted);
    }
  }

  private static void requireCache(Context context) throws IOException
  {
    if (!cacheAccessible(context))
      throw new IOException("Unlock a device with Android 7.0 or later to install the model pack");
  }

  private static void unpack(File archive, File extracted, PackFormat format) throws IOException
  {
    Set<String> remaining = new HashSet<>(format.files);
    long budget = format.maxBytes;
    try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive))))
    {
      ZipEntry entry;
      while ((entry = zip.getNextEntry()) != null)
      {
        String name = entry.getName();
        if (entry.isDirectory() || !remaining.remove(name))
          throw new IOException("Unexpected entry in the sentence model pack");
        long entryBudget = budget;
        if (MANIFEST.equals(name))
          entryBudget = Math.min(budget, 4096);
        else if (CONFIG.equals(name) || GENERATION_CONFIG.equals(name))
          entryBudget = Math.min(budget, 64 * 1024);
        long count = copy(zip, new File(extracted, name), entryBudget, null);
        if (count == 0)
          throw new IOException("Empty model pack entry");
        budget -= count;
      }
    }
    if (!remaining.isEmpty())
      throw new IOException("Incomplete sentence model pack");
  }

  private static void verifyModel(File extracted, PackFormat format) throws IOException
  {
    File manifest = new File(extracted, MANIFEST);
    Properties properties = new Properties();
    try (InputStream stream = new FileInputStream(manifest))
    {
      properties.load(stream);
    }
    if (!matchesManifest(format.language, properties))
      throw new IOException("The model pack is not compatible with the selected language");

    if (format == PackFormat.ENGLISH)
    {
      BartModelSpec.read(extracted);
      return;
    }
    MessageDigest digest = newDigest();
    try (InputStream input = new FileInputStream(new File(extracted, UDPIPE_MODEL)))
    {
      byte[] buffer = new byte[65536];
      int read;
      while ((read = input.read(buffer)) != -1)
        digest.update(buffer, 0, read);
    }
    if (!MessageDigest.isEqual(parseDigest(UDPIPE_SHA256), digest.digest()))
      throw new IOException("The Czech PDT tokenizer model is not the pinned version");
  }

  static boolean matchesManifest(String language, Properties properties)
  {
    PackFormat format = formatFor(language);
    if (format == null)
      return false;
    // Older Czech packs predate the language field and are still accepted for Czech.
    String packLanguage = properties.getProperty("language", format == PackFormat.CZECH ? "cs" : "");
    return format.language.equals(packLanguage) && format.model.equals(properties.getProperty("model"))
        && format.revision.equals(properties.getProperty("revision"))
        && format.version.equals(properties.getProperty("format"));
  }

  private static long copy(InputStream input, File file, long maxBytes, MessageDigest digest)
      throws IOException
  {
    try (FileOutputStream output = new FileOutputStream(file))
    {
      byte[] buffer = new byte[65536];
      long count = 0;
      int read;
      while ((read = input.read(buffer)) != -1)
      {
        if (Thread.currentThread().isInterrupted())
          throw new InterruptedIOException("Model install interrupted");
        count += read;
        if (count > maxBytes)
          throw new IOException("Sentence model pack is too large");
        if (digest != null)
          digest.update(buffer, 0, read);
        output.write(buffer, 0, read);
      }
      output.getFD().sync();
      return count;
    }
  }

  private static MessageDigest newDigest()
  {
    try
    {
      return MessageDigest.getInstance("SHA-256");
    }
    catch (NoSuchAlgorithmException impossible)
    {
      throw new AssertionError(impossible);
    }
  }

  private static byte[] parseDigest(String sha256) throws IOException
  {
    if (!sha256.matches("[0-9a-fA-F]{64}"))
      throw new IOException("Enter the trusted 64-character SHA-256 for the model pack");
    byte[] digest = new byte[32];
    for (int i = 0; i < digest.length; i++)
      digest[i] = (byte)Integer.parseInt(sha256.substring(i * 2, i * 2 + 2), 16);
    return digest;
  }

  private static void deleteTemp(File file)
  {
    if (file == null)
      return;
    File[] children = file.listFiles();
    if (children != null)
      for (File child : children)
        deleteTemp(child);
    file.delete();
  }
}
