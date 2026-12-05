package juloo.keyboard2.sentence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Convert the English checkpoint's tokenized training output to editor text. */
final class EnglishGecDetokenizer
{
  private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{Zs}]+");

  private EnglishGecDetokenizer() {}

  static String restore(String raw)
  {
    if (raw == null)
      return null;
    for (int i = 0; i < raw.length(); i++)
    {
      char c = raw.charAt(i);
      if (c == '\n' || c == '\r' || c == '\u0085' || c == '\u2028' || c == '\u2029')
        return null;
    }

    List<String> tokens = new ArrayList<>();
    for (String token : SEPARATORS.split(raw))
      if (!token.isEmpty())
        tokens.add(token);

    StringBuilder result = new StringBuilder(raw.length());
    boolean suppressSpace = false;
    boolean doubleQuoteOpen = false;
    for (int i = 0; i < tokens.size(); i++)
    {
      String rawToken = tokens.get(i);
      String token = bracket(rawToken);
      boolean decimal = (token.equals(".") || token.equals(",")) && i > 0 && i + 1 < tokens.size()
        && digits(tokens.get(i - 1)) && digits(tokens.get(i + 1));
      boolean currency = (token.equals("$") || token.equals("£") || token.equals("€"))
        && i + 1 < tokens.size() && digits(tokens.get(i + 1));
      boolean wantsLeft = joinsLeft(token);
      boolean wantsRight = joinsRight(token) || decimal || currency;
      if (rawToken.equals("``") || rawToken.equals("''") || rawToken.equals("\""))
      {
        boolean opens = rawToken.equals("``") || (rawToken.equals("\"") && !doubleQuoteOpen);
        doubleQuoteOpen = opens;
        token = "\"";
        wantsLeft = !opens;
        wantsRight = opens;
      }

      if (result.length() > 0 && !suppressSpace && !wantsLeft)
        result.append(' ');
      result.append(token);
      suppressSpace = wantsRight;
    }
    return result.toString();
  }

  private static String bracket(String token)
  {
    switch (token)
    {
      case "-LRB-": return "(";
      case "-RRB-": return ")";
      case "-LSB-": return "[";
      case "-RSB-": return "]";
      case "-LCB-": return "{";
      case "-RCB-": return "}";
      default: return token;
    }
  }

  private static boolean joinsLeft(String token)
  {
    switch (token.toLowerCase(Locale.ROOT).replace('’', '\''))
    {
      case "'":
      case "n't":
      case "'s":
      case "'m":
      case "'d":
      case "'re":
      case "'ve":
      case "'ll": return true;
      default: break;
    }
    for (int i = 0; i < token.length(); i++)
      if (",.!?;:%…)]}”»›".indexOf(token.charAt(i)) < 0)
        return false;
    return true;
  }

  private static boolean joinsRight(String token)
  {
    return token.length() == 1 && "([{“«‹".indexOf(token.charAt(0)) >= 0;
  }

  private static boolean digits(String token)
  {
    for (int i = 0; i < token.length(); i++)
      if (!Character.isDigit(token.charAt(i)))
        return false;
    return !token.isEmpty();
  }
}
