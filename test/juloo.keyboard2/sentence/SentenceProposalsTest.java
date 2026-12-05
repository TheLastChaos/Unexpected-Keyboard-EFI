package juloo.keyboard2.sentence;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class SentenceProposalsTest
{
  @Test
  public void keepsBestScoreForDistinctText()
  {
    CzechSentenceModel.CompletedProposals proposals = new CzechSentenceModel.CompletedProposals(3);
    proposals.add("Děti přišli.", -0.5);
    proposals.add("Děti  přišly.", -0.4);
    proposals.add("Děti př̌išly.", -0.8);
    proposals.add("Děti pr\u030Cišly.", -0.2);
    proposals.add("Děti už přišly.", -0.3);
    proposals.add(null, -0.1);
    proposals.add("   ", -0.1);
    assertEquals(Arrays.asList("Děti pr\u030Cišly.", "Děti už přišly.", "Děti přišli."), proposals.texts());
  }

  @Test
  public void multipleProposalsNeedEnoughDistinctFinishedBeamsToStop()
  {
    CzechSentenceModel.CompletedProposals proposals = new CzechSentenceModel.CompletedProposals(3);
    proposals.add("Děti přišly.", -0.2);
    proposals.add("Děti přišly.", -0.1);
    proposals.add("Děti přišli.", -0.5);
    proposals.add("Děti přišli.", -0.4);
    assertFalse(proposals.canStop(-0.9));
    proposals.add("Děti už přišly.", -0.6);
    assertFalse(proposals.canStop(-0.5));
    assertTrue(proposals.canStop(-0.6));
  }

  @Test
  public void singleProposalKeepsTheOriginalBeamStoppingRule()
  {
    CzechSentenceModel.CompletedProposals proposals = new CzechSentenceModel.CompletedProposals(1);
    proposals.add("Děti přišli.", -0.4);
    proposals.add("Děti přišly.", -0.1);
    proposals.add("Děti přišly.", -0.25);
    assertFalse(proposals.canStop(-0.5));
    proposals.add("Děti už přišly.", -0.3);
    assertFalse(proposals.canStop(-0.05));
    assertTrue(proposals.canStop(-0.1));
    assertEquals(Collections.singletonList("Děti přišly."), proposals.texts());
  }
}
