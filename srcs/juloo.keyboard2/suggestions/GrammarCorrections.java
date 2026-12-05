package juloo.keyboard2.suggestions;

/** A deliberately small set of subject–verb agreement rules. Requiring a
    single explicit subject at sentence start excludes compound subjects. */
final class GrammarCorrections
{
  static String suggest(String literal, String sentenceBefore)
  {
    String subject = SuggestionRanker.normalize(sentenceBefore)
      .replace('\u00A0', ' ').replace('\u202F', ' ').trim();
    String verb = SuggestionRanker.normalize(literal);
    String correction = null;
    if (subject.equals("děti") || subject.equals("ženy") || subject.equals("dívky"))
    {
      switch (verb)
      {
        case "přišli": correction = "přišly"; break;
        case "odešli": correction = "odešly"; break;
        case "šli": correction = "šly"; break;
        case "byli": correction = "byly"; break;
      }
    }
    switch (subject)
    {
      case "i":
        if (verb.equals("is") || verb.equals("are"))
          correction = "am";
        break;
      case "they": case "we": case "you":
        if (verb.equals("is"))
          correction = "are";
        break;
      case "he": case "she": case "it":
        if (verb.equals("are"))
          correction = "is";
        break;
    }
    return correction == null ? null : SuggestionRanker.matchCase(correction, literal);
  }
}
