package juloo.keyboard2.sentence;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import juloo.keyboard2.SentenceTarget;

/** Align space-tokenized model output with the original UDPipe token spans. */
final class SentenceWhitespace
{
  private static final int MAX_TOKENS = 256;

  static List<String> prepareProposals(SentenceTarget target, String[] input, int[] starts,
      int[] ends, List<String> outputs, int maxProposals)
  {
    return prepareProposals(target, outputs, maxProposals,
        output -> restore(target.text, input, starts, ends, output));
  }

  static List<String> prepareRawProposals(SentenceTarget target, List<String> outputs, int maxProposals)
  {
    return prepareProposals(target, outputs, maxProposals, EnglishGecDetokenizer::restore);
  }

  private static List<String> prepareProposals(SentenceTarget target, List<String> outputs,
      int maxProposals, OutputRestoration restore)
  {
    Set<String> replacements = new LinkedHashSet<>();
    for (String output : outputs)
    {
      String correction = target.prepareCorrection(restore.apply(output));
      if (correction != null)
      {
        replacements.add(correction);
        if (replacements.size() == maxProposals)
          break;
      }
    }
    return Collections.unmodifiableList(new ArrayList<>(replacements));
  }

  private interface OutputRestoration
  {
    String apply(String output);
  }

  static String restore(String original, String[] input, int[] starts, int[] ends, String output)
  {
    if (output == null || input.length == 0 || input.length > MAX_TOKENS
        || starts.length != input.length || ends.length != input.length
        || output.indexOf('\n') >= 0 || output.indexOf('\r') >= 0)
      return null;
    List<Span> spans = modelSpans(original, input, starts, ends);
    if (spans == null || spans.isEmpty() || spans.size() > MAX_TOKENS)
      return null;
    List<String> words = tokens(output);
    if (words.isEmpty() || words.size() > MAX_TOKENS)
      return null;
    if (words.size() == spans.size())
    {
      boolean unchanged = true;
      for (int i = 0; i < spans.size(); i++)
        unchanged &= spans.get(i).text.equals(words.get(i));
      if (unchanged)
        return original;
    }

    int[] source = align(spans, words);
    StringBuilder result = new StringBuilder(original.length());
    int lastSource = -1;
    for (int i = 0; i < words.size(); i++)
    {
      String word = words.get(i);
      int index = source[i];
      if (i > 0)
      {
        if (index >= 0 && lastSource >= 0 && index == lastSource + 1
            && (source[i - 1] == lastSource || (!joinsLeft(word) && !joinsRight(words.get(i - 1)))))
          result.append(original, spans.get(lastSource).end, spans.get(index).start);
        else if (!joinsLeft(word) && !joinsRight(words.get(i - 1)))
          result.append(' ');
      }

      if (index >= 0)
      {
        Span span = spans.get(index);
        if (word.equals(span.text))
          result.append(original, span.start, span.end);
        else
          result.append(word);
        lastSource = index;
      }
      else
        result.append(word);
    }
    return result.toString();
  }

  /** BERT splits punctuation inside an individual UDPipe token, e.g. 3.5. */
  private static List<Span> modelSpans(String original, String[] input, int[] starts, int[] ends)
  {
    List<Span> spans = new ArrayList<>();
    int previousEnd = 0;
    for (int i = 0; i < input.length; i++)
    {
      int start = starts[i], end = ends[i];
      String token = input[i];
      if (start < previousEnd || end <= start || end > original.length()
          || token.length() != end - start)
        return null;
      previousEnd = end;
      int segment = 0;
      for (int j = 0; j < token.length();)
      {
        int cp = token.codePointAt(j);
        int next = j + Character.charCount(cp);
        boolean punctuation = CzechWordPiece.isPunctuation(cp);
        if (punctuation || Character.isWhitespace(cp) || Character.isSpaceChar(cp))
        {
          if (j > segment)
            spans.add(new Span(token.substring(segment, j), start + segment, start + j));
          if (punctuation)
            spans.add(new Span(token.substring(j, next), start + j, start + next));
          segment = next;
        }
        else if (cp == 0xfffd || Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT)
          return null;
        j = next;
      }
      if (segment < token.length())
        spans.add(new Span(token.substring(segment), start + segment, end));
    }
    return spans;
  }

  private static final class Span
  {
    final String text;
    final int start;
    final int end;

    Span(String text, int start, int end)
    {
      this.text = text;
      this.start = start;
      this.end = end;
    }
  }

  private static List<String> tokens(String text)
  {
    List<String> result = new ArrayList<>();
    for (String token : text.trim().split("[\\s\\p{Z}]+"))
      if (!token.isEmpty())
        result.add(token);
    return result;
  }

  /** Map substitutions and equal tokens. Insertions get no source span. */
  private static int[] align(List<Span> input, List<String> output)
  {
    int n = input.size();
    int m = output.size();
    int[][] cost = new int[n + 1][m + 1];
    for (int i = n; i >= 0; i--)
      for (int j = m; j >= 0; j--)
      {
        if (i == n)
          cost[i][j] = m - j;
        else if (j == m)
          cost[i][j] = n - i;
        else
          cost[i][j] = Math.min(1 + Math.min(cost[i + 1][j], cost[i][j + 1]),
              substitutionCost(input.get(i).text, output.get(j)) + cost[i + 1][j + 1]);
      }

    int[] source = new int[m];
    int i = 0;
    for (int j = 0; j < m;)
    {
      if (i < n && substitutionCost(input.get(i).text, output.get(j)) < 2
          && cost[i][j] == substitutionCost(input.get(i).text, output.get(j)) + cost[i + 1][j + 1])
        source[j++] = i++;
      else if (i < n && cost[i][j] == 1 + cost[i + 1][j])
        i++;
      else
        source[j++] = -1;
    }
    return source;
  }

  private static int substitutionCost(String original, String replacement)
  {
    if (original.equals(replacement))
      return 0;
    return wordLike(original) == wordLike(replacement) ? 1 : 2;
  }

  private static boolean wordLike(String token)
  {
    return !token.isEmpty() && Character.isLetterOrDigit(token.codePointAt(0));
  }

  private static boolean joinsLeft(String token)
  {
    return token.length() == 1 && ",.!?;:%…)]}”»›".indexOf(token.charAt(0)) >= 0;
  }

  private static boolean joinsRight(String token)
  {
    return token.length() == 1 && "([{„«‹".indexOf(token.charAt(0)) >= 0;
  }
}
