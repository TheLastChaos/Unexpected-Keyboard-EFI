package juloo.keyboard2.sentence;

import java.util.Properties;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModelPackTest
{
  @Test
  public void regionalLocalesUseTheirPrimaryLanguage()
  {
    assertEquals("cs", CzechModelPack.supportedLanguage("cs-CZ"));
    assertEquals("en", CzechModelPack.supportedLanguage("en_US"));
    assertEquals("en", CzechModelPack.supportedLanguage("EN-GB"));
    assertNull(CzechModelPack.supportedLanguage("de-DE"));
    assertNull(CzechModelPack.supportedLanguage(null));
  }

  @Test
  public void legacyCzechManifestStillInstallsForCzech()
  {
    Properties pack = manifest("1", "ufal/transformer-base-geccc-mate",
        "86338eff14fd318c3e8875c911f0778563b4b3b7");
    assertTrue(CzechModelPack.matchesManifest("cs-CZ", pack));
    assertFalse(CzechModelPack.matchesManifest("en", pack));
  }

  @Test
  public void englishManifestRequiresThePinnedModelAndCorrectLanguageAssociation()
  {
    Properties pack = manifest("2", "gotutiyan/gec-bart-base",
        "bb878d72a696f9ea56d9854a27a48027e2eb3874");
    assertFalse(CzechModelPack.matchesManifest("en", pack));
    pack.setProperty("language", "en");
    assertTrue(CzechModelPack.matchesManifest("en-GB", pack));
    assertFalse(CzechModelPack.matchesManifest("cs", pack));
    pack.setProperty("revision", "other");
    assertFalse(CzechModelPack.matchesManifest("en", pack));
  }

  private static Properties manifest(String format, String model, String revision)
  {
    Properties properties = new Properties();
    properties.setProperty("format", format);
    properties.setProperty("model", model);
    properties.setProperty("revision", revision);
    return properties;
  }
}
