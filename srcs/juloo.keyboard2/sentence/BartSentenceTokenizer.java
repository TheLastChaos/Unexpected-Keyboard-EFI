package juloo.keyboard2.sentence;

interface BartSentenceTokenizer
{
  /** A shared inference limit to keep work bounded on mobile. */
  int CONTEXT = 256;

  long[] encode(String text);
  String decode(long[] ids);
}
