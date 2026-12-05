package juloo.keyboard2;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class SpeechModelPackTest
{
  private static final String ABC_HASH =
      "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
  @Rule public TemporaryFolder temp = new TemporaryFolder();

  private static class Progress implements SpeechModelPack.Progress
  {
    int percent;
    boolean cancel;
    public void update(int next) { percent = next; }
    public boolean cancelled() { return cancel; }
  }

  private void copy(String content, long expected, Progress progress, File dest) throws IOException
  {
    SpeechModelPack.copyVerified(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)),
        dest, expected, ABC_HASH, 0, expected, progress);
  }

  private File installGeneration(File parent) throws IOException
  {
    File model = new File(parent, java.util.UUID.randomUUID().toString());
    assertTrue(model.mkdir());
    Files.write(new File(model, "encoder.int8.onnx").toPath(), new byte[]{1, 2, 3});
    try (java.io.DataOutputStream out = new java.io.DataOutputStream(
        new java.io.FileOutputStream(new File(parent, "active"))))
    {
      out.writeUTF(model.getName());
    }
    return model;
  }

  @Test public void removesInstalledFilesAndAllowsReinstall() throws Exception
  {
    File parent = temp.newFolder();
    File model = installGeneration(parent);
    File other = new File(parent, "unrelated");
    assertTrue(other.createNewFile());
    assertEquals(model, SpeechModelPack.installed(parent));
    SpeechModelPack.remove(parent, model);
    assertFalse(model.exists());
    assertFalse(new File(parent, "active").exists());
    assertTrue(other.exists());
    assertNull(SpeechModelPack.installed(parent));
    assertNull(SpeechModelPack.acquireInstalled(parent));
    SpeechModelPack.remove(parent, model);
    File replacement = installGeneration(parent);
    assertEquals(replacement, SpeechModelPack.acquireInstalled(parent));
    SpeechModelPack.release(replacement);
    assertTrue(replacement.exists());
  }

  @Test public void activeSessionsKeepTheirFilesUntilTheLastRelease() throws Exception
  {
    File parent = temp.newFolder();
    File model = installGeneration(parent);
    assertEquals(model, SpeechModelPack.acquireInstalled(parent));
    assertEquals(model, SpeechModelPack.acquireInstalled(parent));
    SpeechModelPack.remove(parent, model);
    assertNull(SpeechModelPack.installed(parent));
    assertNull(SpeechModelPack.acquireInstalled(parent));
    SpeechModelPack.release(model);
    assertTrue(new File(model, "encoder.int8.onnx").exists());
    SpeechModelPack.release(model);
    assertFalse(model.exists());
    assertNull(SpeechModelPack.installed(parent));
  }

  @Test public void lateDeletionAndLeaseReleasePreserveTheNewGeneration() throws Exception
  {
    File parent = temp.newFolder();
    File old = installGeneration(parent);
    assertEquals(old, SpeechModelPack.acquireInstalled(parent));
    SpeechModelPack.remove(parent, old);
    File replacement = installGeneration(parent);
    assertThrows(IOException.class, () -> SpeechModelPack.remove(parent, old));
    SpeechModelPack.release(old);
    assertFalse(old.exists());
    assertEquals(replacement, SpeechModelPack.installed(parent));
    assertTrue(new File(replacement, "encoder.int8.onnx").isFile());
  }

  @Test public void failedRemovalCanBeRetriedWithoutLoadingPartialWeights() throws Exception
  {
    File parent = temp.newFolder();
    File model = installGeneration(parent);
    // A nonempty unexpected subdirectory makes an unlink fail on Windows and Unix.
    File blocked = new File(model, "blocked");
    assertTrue(blocked.mkdir());
    File child = new File(blocked, "held");
    assertTrue(child.createNewFile());
    assertThrows(IOException.class, () -> SpeechModelPack.remove(parent, model));
    assertEquals(model, SpeechModelPack.installed(parent));
    assertNull(SpeechModelPack.acquireInstalled(parent));
    assertTrue(child.delete());
    SpeechModelPack.remove(parent, model);
    assertFalse(model.exists());
    assertNull(SpeechModelPack.installed(parent));
  }

  @Test public void verifiesLengthAndDigestBeforeReturning() throws Exception
  {
    File dest = temp.newFile();
    Progress progress = new Progress();
    copy("abc", 3, progress, dest);
    assertArrayEquals("abc".getBytes(StandardCharsets.UTF_8), Files.readAllBytes(dest.toPath()));
    assertEquals(99, progress.percent);
    assertThrows(IOException.class, () -> copy("abd", 3, progress, dest));
    assertThrows(IOException.class, () -> copy("ab", 3, progress, dest));
    assertThrows(IOException.class, () -> copy("abcd", 3, progress, dest));
  }

  @Test public void cancellationInterruptsCopy() throws Exception
  {
    Progress progress = new Progress();
    progress.cancel = true;
    File dest = temp.newFile();
    assertThrows(InterruptedIOException.class, () -> copy("abc", 3, progress, dest));
    assertEquals(0, dest.length());
  }

  @Test public void modelUrlsAndRedirectsRequireHttps() throws Exception
  {
    URL base = new URL("https://example.org/models/pack.json");
    assertEquals("https://example.org/models/encoder.onnx",
        SpeechModelPack.https(new URL(base, "encoder.onnx")).toString());
    assertThrows(IOException.class, () -> SpeechModelPack.https(new URL(base, "http://example.org/model")));
    assertThrows(IOException.class, () -> SpeechModelPack.https(new URL(base, "file:/data/model")));
    assertThrows(IOException.class, () -> SpeechModelPack.https(new URL("https://user:pass@example.org/model")));
  }
}
