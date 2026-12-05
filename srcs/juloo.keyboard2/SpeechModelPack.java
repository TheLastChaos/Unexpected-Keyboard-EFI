package juloo.keyboard2;

import android.content.Context;
import android.os.Build;
import android.os.UserManager;
import androidx.core.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;

/** Downloaded data only. Speech, transcripts and editor context never enter this class. */
final class SpeechModelPack
{
  static final String ENABLED_KEY = "builtin_dictation";
  private static final String[] FILES = {"encoder.int8.onnx", "decoder.int8.onnx",
      "joiner.int8.onnx", "tokens.txt"};
  private static final String MIRROR = "https://github.com/TheLastChaos/Unexpected-Keyboard-EFI/"
      + "releases/download/parakeet-ultra-v1/parakeet-ultra-";
  private static final long MAX_BYTES = 2L * 1024 * 1024 * 1024;
  // A session can be queued before its worker opens all three model files.
  private static final Map<File, Integer> sessions = new HashMap<>();

  interface Progress
  {
    void update(int percent);
    boolean cancelled();
  }

  static boolean supported(Context context)
  {
    if (Build.VERSION.SDK_INT < 24)
      return false;
    UserManager manager = context.getSystemService(UserManager.class);
    return manager != null && manager.isUserUnlocked();
  }

  private static File root(Context context)
  {
    return new File(context.getNoBackupFilesDir(), "speech-models");
  }

  private static File referencedModel(File parent)
  {
    AtomicFile active = new AtomicFile(new File(parent, "active"));
    try (DataInputStream input = new DataInputStream(active.openRead()))
    {
      String generation = input.readUTF();
      if (generation.matches("[0-9a-f-]{36}"))
        return new File(parent, generation);
    }
    catch (IOException ignored) {}
    return null;
  }

  private static File active(File parent)
  {
    File model = referencedModel(parent);
    return model != null && model.isDirectory() ? model : null;
  }

  private static File deletionMarker(File model)
  {
    return new File(model.getParentFile(), model.getName() + ".deleting");
  }

  static File installed(Context context)
  {
    return supported(context) ? installed(root(context)) : null;
  }

  static synchronized File installed(File parent)
  {
    File model = active(parent);
    // A failed unlink remains visible in Settings for another deletion attempt.
    if (model != null && sessions.containsKey(model) && deletionMarker(model).exists())
      return null;
    return model;
  }

  static File acquireInstalled(Context context)
  {
    return supported(context) ? acquireInstalled(root(context)) : null;
  }

  static synchronized File acquireInstalled(File parent)
  {
    File model = active(parent);
    if (model == null || deletionMarker(model).exists())
      return null;
    Integer users = sessions.get(model);
    sessions.put(model, users == null ? 1 : users + 1);
    return model;
  }

  static void release(File model)
  {
    synchronized (SpeechModelPack.class)
    {
      Integer users = sessions.get(model);
      if (users == null) return;
      if (users > 1)
      {
        sessions.put(model, users - 1);
        return;
      }
      sessions.remove(model);
      if (model.equals(active(model.getParentFile())) && !deletionMarker(model).exists())
        return;
    }
    removeDirectory(model);
  }

  /** Settings serializes this with installs. A confirmation applies only to its displayed generation. */
  static void remove(Context context, File expected) throws IOException
  {
    if (!supported(context))
      throw new IOException("Unlock the device to delete the speech model");
    remove(root(context), expected);
  }

  static void remove(File parent, File expected) throws IOException
  {
    File model;
    synchronized (SpeechModelPack.class)
    {
      model = active(parent);
      if (model == null) return;
      if (!model.equals(expected))
        throw new IOException("The installed speech model has changed");
      // Persist the intent before touching weights. A partially removed pack must never be opened.
      deletionMarker(model).createNewFile();
      if (sessions.containsKey(model))
        return;
    }
    if (!removeDirectory(model))
      throw new IOException("Could not remove all speech model files");
  }

  static String installedName(File model)
  {
    if (model != null)
      try (DataInputStream input = new DataInputStream(
          new java.io.FileInputStream(new File(model, "name"))))
      {
        return input.readUTF();
      }
      catch (IOException ignored) {}
    return null;
  }

  private static void publish(File parent, File model) throws IOException
  {
    AtomicFile active = new AtomicFile(new File(parent, "active"));
    File previous;
    synchronized (SpeechModelPack.class)
    {
      previous = active(parent);
      FileOutputStream output = active.startWrite();
      try
      {
        new DataOutputStream(output).writeUTF(model.getName());
        active.finishWrite(output);
      }
      catch (IOException e)
      {
        active.failWrite(output);
        throw e;
      }
      if (previous == null || sessions.containsKey(previous)) return;
    }
    removeDirectory(previous);
  }

  // Settings runs installs serially on one worker.
  static void install(Context context, String address, Progress progress) throws IOException
  {
    if (!supported(context))
      throw new IOException("Unlock a device running Android 7.0 or later");
    boolean preset = address.isEmpty();
    URL manifestUrl = preset ? null : https(new URL(address));
    JSONObject manifest;
    try
    {
      byte[] content;
      if (preset)
      {
        try (InputStream input = context.getAssets().open("parakeet-ultra.json"))
        {
          content = readManifest(input);
        }
      }
      else
      {
        HttpsURLConnection connection = connect(manifestUrl);
        try (InputStream input = connection.getInputStream())
        {
          // Resolve relative assets against the entered URL. GitHub redirects the manifest
          // to a temporary CDN address where sibling release asset names do not resolve.
          content = readManifest(input);
        }
        finally { connection.disconnect(); }
      }
      manifest = new JSONObject(new String(content, java.nio.charset.StandardCharsets.UTF_8));
      if (!"parakeet-tdt-int8-v1".equals(manifest.getString("format")))
        throw new IOException("Unsupported speech model format");
    }
    catch (JSONException e) { throw new IOException("Invalid speech model manifest", e); }

    File parent = root(context);
    if (!parent.isDirectory() && !parent.mkdirs())
      throw new IOException("Cannot create the speech model directory");
    // Reclaim staging files left by process death, preserving the active pack and live sessions.
    File[] children = parent.listFiles();
    if (children != null)
      for (File child : children)
      {
        if (!child.isDirectory()) continue;
        synchronized (SpeechModelPack.class)
        {
          if (child.equals(active(parent)) || sessions.containsKey(child)) continue;
        }
        removeDirectory(child);
      }
    File staging = new File(parent, UUID.randomUUID().toString());
    if (!staging.mkdir())
      throw new IOException("Cannot create speech model staging directory");
    boolean published = false;
    try
    {
      String name = manifest.getString("name").trim();
      JSONObject files = manifest.getJSONObject("files");
      if (name.isEmpty() || name.length() > 100 || files.length() != FILES.length)
        throw new IOException("Invalid speech model manifest fields");
      long total = 0;
      for (String filename : FILES)
      {
        JSONObject entry = files.getJSONObject(filename);
        long bytes = entry.getLong("bytes");
        if (bytes <= 0 || bytes > MAX_BYTES - total
            || ("tokens.txt".equals(filename) && bytes > 8 * 1024 * 1024)
            || !entry.getString("sha256").matches("[a-fA-F0-9]{64}"))
          throw new IOException("Invalid size or SHA-256 for " + filename);
        https(new URL(manifestUrl, entry.getString("url")));
        total += bytes;
      }
      if (parent.getUsableSpace() < total)
        throw new IOException("Not enough free storage for this speech model");
      long done = 0;
      for (String filename : FILES)
      {
        checkCancelled(progress);
        JSONObject entry = files.getJSONObject(filename);
        URL original = https(new URL(manifestUrl, entry.getString("url")));
        File dest = new File(staging, filename);
        long bytes = entry.getLong("bytes");
        String hash = entry.getString("sha256");
        if (preset)
        {
          try
          {
            download(new URL(MIRROR + filename), dest, bytes, hash, done, total, progress);
          }
          catch (IOException mirrorUnavailable)
          {
            checkCancelled(progress);
            download(original, dest, bytes, hash, done, total, progress);
          }
        }
        else
          download(original, dest, bytes, hash, done, total, progress);
        done += bytes;
      }
      checkCancelled(progress);
      if (!preset)
      {
        progress.update(100);
        try (ParakeetModel model = new ParakeetModel(staging))
        {
          model.transcribe(new short[16000]);
        }
        catch (Exception | LinkageError e)
        {
          throw new IOException("The downloaded engine is incompatible with this keyboard", e);
        }
      }
      try (DataOutputStream output = new DataOutputStream(new FileOutputStream(new File(staging, "name"))))
      {
        output.writeUTF(name);
      }
      checkCancelled(progress);
      publish(parent, staging);
      published = true;
    }
    catch (JSONException e) { throw new IOException("Invalid speech model manifest", e); }
    finally
    {
      if (!published)
        removeDirectory(staging);
    }
  }

  private static byte[] readManifest(InputStream input) throws IOException
  {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    byte[] buffer = new byte[4096];
    int count;
    while ((count = input.read(buffer)) != -1)
    {
      if (output.size() + count > 32768)
        throw new IOException("Speech model manifest exceeds 32 KiB");
      output.write(buffer, 0, count);
    }
    return output.toByteArray();
  }

  static URL https(URL url) throws IOException
  {
    if (!"https".equals(url.getProtocol()) || url.getHost().isEmpty() || url.getUserInfo() != null)
      throw new IOException("The speech model source must use HTTPS");
    return url;
  }

  private static HttpsURLConnection connect(URL url) throws IOException
  {
    for (int i = 0; i <= 5; i++)
    {
      HttpsURLConnection conn = (HttpsURLConnection)https(url).openConnection();
      conn.setInstanceFollowRedirects(false);
      conn.setUseCaches(false);
      conn.setConnectTimeout(15000);
      conn.setReadTimeout(30000);
      try
      {
        int status = conn.getResponseCode();
        if (status == 200)
          return conn;
        String location = conn.getHeaderField("Location");
        if (status < 300 || status >= 400 || location == null)
          throw new IOException("Model server returned HTTP " + status);
        url = new URL(url, location);
      }
      catch (IOException e)
      {
        conn.disconnect();
        throw e;
      }
      conn.disconnect();
    }
    throw new IOException("Too many redirects for speech model");
  }

  private static void download(URL url, File file, long expected, String hash, long done,
      long total, Progress progress) throws IOException
  {
    HttpsURLConnection connection = connect(url);
    try (InputStream input = connection.getInputStream())
    {
      copyVerified(input, file, expected, hash, done, total, progress);
    }
    finally { connection.disconnect(); }
  }

  static void copyVerified(InputStream input, File file, long expected, String hash, long done,
      long total, Progress progress) throws IOException
  {
    try (FileOutputStream output = new FileOutputStream(file))
    {
      byte[] buffer = new byte[128 * 1024];
      MessageDigest digest;
      try { digest = MessageDigest.getInstance("SHA-256"); }
      catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
      long size = 0;
      int count;
      while ((count = input.read(buffer)) != -1)
      {
        checkCancelled(progress);
        size += count;
        if (size > expected)
          throw new IOException("Speech model file exceeds its declared size");
        digest.update(buffer, 0, count);
        output.write(buffer, 0, count);
        progress.update((int)((done + size) * 99 / total));
      }
      byte[] checksum = digest.digest();
      if (size != expected)
        throw new IOException("Incomplete speech model file");
      for (int i = 0; i < checksum.length; i++)
        if ((checksum[i] & 255) != Integer.parseInt(hash.substring(i * 2, i * 2 + 2), 16))
          throw new IOException("Speech model file failed SHA-256 verification");
      output.getFD().sync();
    }
  }

  private static void checkCancelled(Progress progress) throws InterruptedIOException
  {
    if (progress.cancelled())
      throw new InterruptedIOException("Download cancelled");
  }

  private static boolean removeDirectory(File dir)
  {
    File[] files = dir.listFiles();
    if (files != null)
      for (File f : files)
        f.delete();
    if (!dir.delete() && dir.exists())
      return false;
    File marker = deletionMarker(dir);
    if (marker.exists())
    {
      synchronized (SpeechModelPack.class)
      {
        File parent = dir.getParentFile();
        if (dir.equals(referencedModel(parent)))
          new AtomicFile(new File(parent, "active")).delete();
        marker.delete();
      }
    }
    return true;
  }
}
