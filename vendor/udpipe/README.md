# UDPipe 1 library

The C++ amalgamation and MPL 2.0 license in this directory come unchanged from the [ÚFAL UDPipe 1.3.1.1 source distribution](https://pypi.org/project/ufal.udpipe/1.3.1.1/). Its SHA-256 is `936e2448523c5010c07af45755b9bc1f86f28c7c25af1a510422519568bb8d04`. The two source files are under `ufal/udpipe/` in that archive.

The JNI wrapper uses the Czech PDT tokenizer provided by the optional model pack. The [UDPipe TokenRange API](https://ufal.mff.cuni.cz/udpipe/1/api-reference#token::get_token_range) reports code point offsets. The wrapper validates each offset before mapping it to the editor's UTF-16 range. It skips sentences that contain a multiword token because its expanded words lack independent ranges in the original text.
